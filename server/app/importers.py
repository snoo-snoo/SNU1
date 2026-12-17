from __future__ import annotations

import json
import re
import uuid
import zipfile
from pathlib import Path
from urllib.parse import urlparse

import httpx

from .config import settings
from .models import ImportedFile, ImportUrlResponse

SUPPORTED_MODEL_EXTS = {".stl", ".stp", ".step", ".3mf", ".obj"}

_THINGIVERSE_RE = re.compile(r"thingiverse\.com/(?:thing:|things/)(\d+)", re.IGNORECASE)
_PRINTABLES_RE = re.compile(r"printables\.com/model/(\d+)", re.IGNORECASE)


def sanitize_filename(name: str) -> str:
    base = Path(name).name
    cleaned = re.sub(r"[^A-Za-z0-9._-]+", "_", base).strip("._")
    return cleaned or "model.stl"


def _meta_path(file_id: str) -> Path:
    return settings.imports_dir / f"{file_id}.json"


def register_imported_file(item: ImportedFile) -> ImportedFile:
    settings.ensure_dirs()
    _meta_path(item.file_id).write_text(item.model_dump_json(), encoding="utf-8")
    return item


def load_imported_file(file_id: str) -> ImportedFile | None:
    path = _meta_path(file_id)
    if not path.exists():
        return None
    return ImportedFile.model_validate_json(path.read_text(encoding="utf-8"))


async def resolve_imported_file_to_disk(file_id: str) -> Path:
    item = load_imported_file(file_id)
    if not item:
        raise FileNotFoundError(f"Importierte Datei {file_id} nicht gefunden.")

    if item.local_path and Path(item.local_path).exists():
        return Path(item.local_path)

    if not item.download_url:
        raise ValueError(f"Keine Download-URL für Datei {item.filename} vorhanden.")

    dest = settings.imports_dir / f"{file_id}_{sanitize_filename(item.filename)}"
    headers = {"User-Agent": "SNU1-Bridge/1.0"}
    if settings.thingiverse_token and "thingiverse.com" in item.download_url:
        headers["Authorization"] = f"Bearer {settings.thingiverse_token}"

    async with httpx.AsyncClient(timeout=120.0, follow_redirects=True, headers=headers) as client:
        resp = await client.get(item.download_url)
        resp.raise_for_status()
        dest.write_bytes(resp.content)

    item.local_path = str(dest)
    item.size_bytes = dest.stat().st_size
    register_imported_file(item)
    return dest


def extract_models_from_zip(zip_path: Path, prefix: str = "") -> list[ImportedFile]:
    settings.ensure_dirs()
    extracted: list[ImportedFile] = []
    with zipfile.ZipFile(zip_path, "r") as zf:
        for info in zf.infolist():
            if info.is_dir():
                continue
            ext = Path(info.filename).suffix.lower()
            if ext not in SUPPORTED_MODEL_EXTS:
                continue
            file_id = uuid.uuid4().hex[:12]
            clean_name = sanitize_filename(Path(info.filename).name)
            dest = settings.imports_dir / f"{file_id}_{clean_name}"
            dest.write_bytes(zf.read(info))
            item = ImportedFile(
                file_id=file_id,
                filename=f"{prefix}{clean_name}" if prefix else clean_name,
                extension=ext,
                size_bytes=dest.stat().st_size,
                local_path=str(dest),
            )
            register_imported_file(item)
            extracted.append(item)
    return extracted


async def _import_thingiverse(thing_id: str, original_url: str) -> ImportUrlResponse:
    token = settings.thingiverse_token.strip()
    if not token:
        raise ValueError(
            "Für Thingiverse-Links bitte einmalig einen kostenlosen THINGIVERSE_TOKEN in "
            "server/.env auf tilda eintragen (https://www.thingiverse.com/apps)."
        )

    headers = {"Authorization": f"Bearer {token}", "User-Agent": "SNU1-Bridge/1.0"}
    async with httpx.AsyncClient(timeout=25.0, headers=headers) as client:
        meta_resp = await client.get(f"https://api.thingiverse.com/things/{thing_id}")
        meta_resp.raise_for_status()
        meta = meta_resp.json()

        files_resp = await client.get(f"https://api.thingiverse.com/things/{thing_id}/files")
        files_resp.raise_for_status()
        raw_files = files_resp.json()

    title = meta.get("name") or f"Thingiverse #{thing_id}"
    thumbnail = meta.get("thumbnail") or (meta.get("default_image") or {}).get("url")

    files: list[ImportedFile] = []
    for entry in raw_files if isinstance(raw_files, list) else []:
        name = str(entry.get("name") or "")
        ext = Path(name).suffix.lower()
        if ext not in SUPPORTED_MODEL_EXTS:
            continue
        dl_url = entry.get("direct_url") or entry.get("download_url") or entry.get("public_url")
        if not dl_url:
            continue
        item = ImportedFile(
            file_id=uuid.uuid4().hex[:12],
            filename=sanitize_filename(name),
            extension=ext,
            size_bytes=entry.get("size"),
            download_url=dl_url,
        )
        register_imported_file(item)
        files.append(item)

    if not files:
        raise ValueError("In diesem Thingiverse-Projekt wurden keine druckbaren 3D-Dateien (.stl/.stp/.3mf/.obj) gefunden.")

    return ImportUrlResponse(
        source="thingiverse",
        title=title,
        source_url=original_url,
        thumbnail_url=thumbnail,
        files=files,
    )


async def _import_printables(model_id: str, original_url: str) -> ImportUrlResponse:
    query = """
    query PrintDetail($id: ID!) {
      print(id: $id) {
        name
        image { filePath }
        stls { id name fileSize filePath }
        slas { id name fileSize filePath }
      }
    }
    """
    async with httpx.AsyncClient(
        timeout=25.0,
        headers={
            "Content-Type": "application/json",
            "User-Agent": "SNU1-Bridge/1.0",
        },
    ) as client:
        resp = await client.post(
            "https://api.printables.com/graphql/",
            json={"query": query, "variables": {"id": model_id}},
        )
        resp.raise_for_status()
        data = resp.json().get("data", {}).get("print") or {}

        title = data.get("name") or f"Printables #{model_id}"
        img_path = (data.get("image") or {}).get("filePath")
        thumbnail = f"https://media.printables.com/{img_path}" if img_path else None

        files: list[ImportedFile] = []
        for entry in data.get("stls") or []:
            name = str(entry.get("name") or "")
            ext = Path(name).suffix.lower()
            if ext not in SUPPORTED_MODEL_EXTS:
                continue
            file_id_remote = entry.get("id")
            if not file_id_remote:
                continue
            dl_query = """
            query GetDownloadLink($id: ID!) {
              getDownloadLink(id: $id, modelId: "%s", fileType: "stl", source: "model_detail") {
                ok
                output { link }
              }
            }
            """ % model_id
            dl_url: str | None = None
            try:
                dl_resp = await client.post("https://api.printables.com/graphql/", json={"query": dl_query, "variables": {"id": file_id_remote}})
                if dl_resp.is_success:
                    dl_url = (
                        dl_resp.json()
                        .get("data", {})
                        .get("getDownloadLink", {})
                        .get("output", {})
                        .get("link")
                    )
            except Exception:
                dl_url = None

            if not dl_url and entry.get("filePath"):
                dl_url = f"https://files.printables.com/{entry['filePath']}"

            if dl_url:
                item = ImportedFile(
                    file_id=uuid.uuid4().hex[:12],
                    filename=sanitize_filename(name),
                    extension=ext,
                    size_bytes=entry.get("fileSize"),
                    download_url=dl_url,
                )
                register_imported_file(item)
                files.append(item)

    if not files:
        raise ValueError("Konnte keine 3D-Dateien aus dem Printables-Link laden. Alternativ die Datei direkt teilen.")

    return ImportUrlResponse(
        source="printables",
        title=title,
        source_url=original_url,
        thumbnail_url=thumbnail,
        files=files,
    )


async def _import_direct_url(url: str) -> ImportUrlResponse:
    parsed = urlparse(url)
    name = sanitize_filename(Path(parsed.path).name or "download.stl")
    ext = Path(name).suffix.lower()

    async with httpx.AsyncClient(timeout=120.0, follow_redirects=True, headers={"User-Agent": "SNU1-Bridge/1.0"}) as client:
        resp = await client.get(url)
        resp.raise_for_status()
        content = resp.content

    settings.ensure_dirs()
    file_id = uuid.uuid4().hex[:12]

    if ext == ".zip":
        tmp_zip = settings.imports_dir / f"{file_id}.zip"
        tmp_zip.write_bytes(content)
        extracted = extract_models_from_zip(tmp_zip)
        tmp_zip.unlink(missing_ok=True)
        if not extracted:
            raise ValueError("ZIP enthält keine druckbaren 3D-Dateien (.stl/.stp/.3mf/.obj).")
        return ImportUrlResponse(
            source="direct",
            title=Path(name).stem,
            source_url=url,
            files=extracted,
        )

    if ext not in SUPPORTED_MODEL_EXTS:
        raise ValueError(
            f"Nicht unterstützter Link/Dateityp ({ext or 'unbekannt'}). "
            "Unterstützt: Thingiverse-Links, Printables-Links sowie .stp, .step, .stl, .3mf, .obj, .zip."
        )

    dest = settings.imports_dir / f"{file_id}_{name}"
    dest.write_bytes(content)
    item = ImportedFile(
        file_id=file_id,
        filename=name,
        extension=ext,
        size_bytes=dest.stat().st_size,
        local_path=str(dest),
    )
    register_imported_file(item)
    return ImportUrlResponse(
        source="direct",
        title=Path(name).stem,
        source_url=url,
        files=[item],
    )


async def import_from_url(raw_url: str) -> ImportUrlResponse:
    url = raw_url.strip()
    if not url:
        raise ValueError("Bitte eine gültige URL angeben.")

    # Extract first URL if shared text includes title + link (e.g. from Chrome Share Sheet)
    url_match = re.search(r"https?://\S+", url)
    if url_match:
        url = url_match.group(0).rstrip(".,);")

    if m := _THINGIVERSE_RE.search(url):
        return await _import_thingiverse(m.group(1), url)

    if m := _PRINTABLES_RE.search(url):
        return await _import_printables(m.group(1), url)

    return await _import_direct_url(url)
