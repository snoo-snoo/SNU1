from __future__ import annotations

import uuid
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, HTMLResponse

from .config import settings
from .importers import (
    SUPPORTED_MODEL_EXTS,
    extract_models_from_zip,
    import_from_url,
    resolve_imported_file_to_disk,
    sanitize_filename,
)
from .models import (
    ControlResponse,
    ImportUrlRequest,
    ImportUrlResponse,
    PrinterStatus,
    QualityPreset,
    SendJobRequest,
    SendJobResponse,
    SliceFromImportRequest,
    SliceJobResponse,
    SliceOptions,
    SupportPreset,
)
from .moonraker import MoonrakerClient
from .slicer import load_job, slice_model


@asynccontextmanager
async def lifespan(_: FastAPI):
    settings.ensure_dirs()
    yield


app = FastAPI(title="SNU1 Slice-Bridge", version="1.0.0", lifespan=lifespan)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)


def get_moonraker() -> MoonrakerClient:
    return MoonrakerClient()


@app.get("/", response_class=HTMLResponse)
async def root_page() -> str:
    return f"""<!doctype html>
<html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>SNU1 Slice-Bridge</title>
<style>body{{font-family:system-ui,sans-serif;max-width:560px;margin:3rem auto;padding:0 1rem;color:#1b1b1f;}}
code{{background:#f0f0f5;padding:2px 6px;border-radius:6px;}} .ok{{color:#1b7f4b;font-weight:600;}}</style></head>
<body>
<h1>SNU1 Slice-Bridge</h1>
<p class="ok">● Server läuft</p>
<p>Snapmaker U1: <code>{settings.printer_url}</code></p>
<p>Trage diese Adresse in der <strong>SNU1</strong>-App auf euren Pixel 9 ein.</p>
<p><a href="/api/status">Live-Druckerstatus (JSON)</a> · <a href="/docs">API-Doku</a></p>
</body></html>"""


@app.get("/api/health")
async def health() -> dict[str, str]:
    return {"status": "ok", "printer_url": settings.printer_url}


@app.get("/api/status", response_model=PrinterStatus)
async def printer_status() -> PrinterStatus:
    return await get_moonraker().get_status()


@app.post("/api/import-url", response_model=ImportUrlResponse)
async def api_import_url(req: ImportUrlRequest) -> ImportUrlResponse:
    try:
        return await import_from_url(req.url)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=502, detail=f"URL-Import fehlgeschlagen: {exc}") from exc


@app.post("/api/upload-zip", response_model=ImportUrlResponse)
async def api_upload_zip(file: UploadFile = File(...)) -> ImportUrlResponse:
    settings.ensure_dirs()
    filename = sanitize_filename(file.filename or "archive.zip")
    if Path(filename).suffix.lower() != ".zip":
        raise HTTPException(status_code=400, detail="Bitte eine .zip-Datei hochladen.")
    tmp = settings.uploads_dir / f"{uuid.uuid4().hex[:12]}_{filename}"
    tmp.write_bytes(await file.read())
    try:
        items = extract_models_from_zip(tmp)
    finally:
        tmp.unlink(missing_ok=True)
    if not items:
        raise HTTPException(status_code=400, detail="ZIP enthält keine 3D-Dateien (.stp/.stl/.3mf/.obj).")
    return ImportUrlResponse(
        source="zip",
        title=Path(filename).stem,
        source_url=filename,
        files=items,
    )


@app.post("/api/slice", response_model=SliceJobResponse)
async def api_slice_upload(
    file: UploadFile = File(...),
    toolhead: int = Form(0),
    material: str | None = Form(None),
    quality: QualityPreset = Form("standard"),
    supports: SupportPreset = Form("none"),
    infill: int = Form(15),
    copies: int = Form(1),
    auto_orient: bool = Form(True),
) -> SliceJobResponse:
    settings.ensure_dirs()
    filename = sanitize_filename(file.filename or "model.stl")
    ext = Path(filename).suffix.lower()
    if ext not in SUPPORTED_MODEL_EXTS:
        raise HTTPException(
            status_code=400,
            detail=f"Dateiformat '{ext}' wird nicht unterstützt. Erlaubt: .stp, .step, .stl, .3mf, .obj",
        )

    dest = settings.uploads_dir / f"{uuid.uuid4().hex[:12]}_{filename}"
    dest.write_bytes(await file.read())

    options = SliceOptions(
        toolhead=toolhead,
        material=material,
        quality=quality,
        supports=supports,
        infill=infill,
        copies=copies,
        auto_orient=auto_orient,
    )
    status = await get_moonraker().get_status()
    try:
        return await slice_model(dest, filename, options, status)
    except Exception as exc:
        raise HTTPException(status_code=500, detail=str(exc)) from exc


@app.post("/api/slice-import", response_model=SliceJobResponse)
async def api_slice_import(req: SliceFromImportRequest) -> SliceJobResponse:
    try:
        local_path = await resolve_imported_file_to_disk(req.file_id)
    except FileNotFoundError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc
    except Exception as exc:
        raise HTTPException(status_code=502, detail=f"Download fehlgeschlagen: {exc}") from exc

    status = await get_moonraker().get_status()
    original_name = local_path.name.split("_", 1)[1] if "_" in local_path.name else local_path.name
    try:
        return await slice_model(local_path, original_name, req, status)
    except Exception as exc:
        raise HTTPException(status_code=500, detail=str(exc)) from exc


@app.get("/api/jobs/{job_id}/thumbnail")
async def api_job_thumbnail(job_id: str) -> FileResponse:
    job = load_job(job_id)
    if not job or not job.get("thumb_path"):
        raise HTTPException(status_code=404, detail="Kein Vorschaubild vorhanden.")
    path = Path(job["thumb_path"])
    if not path.exists():
        raise HTTPException(status_code=404, detail="Vorschaubild nicht gefunden.")
    return FileResponse(path, media_type="image/png")


@app.post("/api/jobs/{job_id}/send", response_model=SendJobResponse)
async def api_send_job(job_id: str, req: SendJobRequest) -> SendJobResponse:
    job = load_job(job_id)
    if not job:
        raise HTTPException(status_code=404, detail="Slice-Job nicht gefunden.")
    gcode_path = Path(job["gcode_path"])
    if not gcode_path.exists():
        raise HTTPException(status_code=404, detail="G-Code-Datei nicht mehr vorhanden.")

    remote_name = job["response"]["gcode_filename"]
    try:
        return await get_moonraker().upload_and_optionally_start(
            job_id=job_id,
            gcode_path=gcode_path,
            remote_filename=remote_name,
            start=req.start,
        )
    except Exception as exc:
        raise HTTPException(status_code=502, detail=f"Senden an Snapmaker U1 fehlgeschlagen: {exc}") from exc


@app.post("/api/printer/{action}", response_model=ControlResponse)
async def api_printer_control(action: str) -> ControlResponse:
    if action not in ("pause", "resume", "cancel"):
        raise HTTPException(status_code=400, detail="Erlaubte Aktionen: pause, resume, cancel")
    try:
        return await get_moonraker().control_print(action)
    except Exception as exc:
        raise HTTPException(status_code=502, detail=f"Drucker-Steuerung fehlgeschlagen: {exc}") from exc
