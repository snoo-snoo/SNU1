from __future__ import annotations

import asyncio
import base64
import json
import re
import uuid
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

from .config import settings
from .importers import sanitize_filename
from .models import PrinterStatus, SliceJobResponse, SliceOptions
from .profiles import build_job_profiles

_TIME_RE = re.compile(r";\s*estimated printing time.*?=\s*(.+)", re.IGNORECASE)
_GRAMS_RE = re.compile(r";\s*total filament used \[g\]\s*=\s*([0-9.,\s]+)", re.IGNORECASE)


def parse_duration_text(text: str) -> int | None:
    """Parses OrcaSlicer duration strings like '1d 2h 15m 30s' or '42m 10s' into seconds."""
    total = 0
    matched = False
    for value, unit in re.findall(r"(\d+)\s*([dhms])", text.lower()):
        matched = True
        v = int(value)
        if unit == "d":
            total += v * 86400
        elif unit == "h":
            total += v * 3600
        elif unit == "m":
            total += v * 60
        elif unit == "s":
            total += v
    return total if matched else None


def format_duration_de(seconds: int | None) -> str | None:
    if seconds is None:
        return None
    if seconds < 60:
        return f"{seconds} Sek."
    minutes = round(seconds / 60)
    hours, mins = divmod(minutes, 60)
    if hours == 0:
        return f"{mins} Min."
    return f"{hours} Std. {mins:02d} Min."


def parse_gcode_metadata(gcode_text: str) -> tuple[int | None, float | None]:
    print_time_sec: int | None = None
    filament_grams: float | None = None

    # OrcaSlicer writes summary comments near the top and bottom of the gcode
    lines = gcode_text.splitlines()
    sample = lines[:250] + lines[-250:]
    for line in sample:
        if print_time_sec is None:
            if m := _TIME_RE.search(line):
                print_time_sec = parse_duration_text(m.group(1))
        if filament_grams is None:
            if m := _GRAMS_RE.search(line):
                nums = [float(x.strip()) for x in m.group(1).split(",") if x.strip()]
                if nums:
                    filament_grams = round(sum(nums), 1)
        if print_time_sec is not None and filament_grams is not None:
            break

    return print_time_sec, filament_grams


def parse_slice_info_xml(xml_bytes: bytes) -> tuple[int | None, float | None]:
    try:
        root = ET.fromstring(xml_bytes)
    except ET.ParseError:
        return None, None

    pred_sec: int | None = None
    weight_g: float | None = None
    for meta in root.findall(".//metadata"):
        key = meta.attrib.get("key")
        val = meta.attrib.get("value")
        if not val:
            continue
        if key == "prediction":
            try:
                pred_sec = int(float(val))
            except ValueError:
                pass
        elif key == "weight":
            try:
                weight_g = round(float(val), 1)
            except ValueError:
                pass
    return pred_sec, weight_g


def inject_thumbnail_comment(gcode_bytes: bytes, png_bytes: bytes) -> bytes:
    """Adds a standard Klipper/Fluidd thumbnail header if the G-code lacks one."""
    head = gcode_bytes[:4096]
    if b"; thumbnail begin" in head:
        return gcode_bytes
    b64 = base64.b64encode(png_bytes).decode("ascii")
    lines = ["; thumbnail begin 300x300 " + str(len(b64))]
    for i in range(0, len(b64), 78):
        lines.append("; " + b64[i : i + 78])
    lines.append("; thumbnail end\n")
    return ("\n".join(lines)).encode("utf-8") + gcode_bytes


def job_metadata_path(job_id: str) -> Path:
    return settings.jobs_dir / job_id / "job.json"


def load_job(job_id: str) -> dict | None:
    meta = job_metadata_path(job_id)
    if not meta.exists():
        return None
    return json.loads(meta.read_text(encoding="utf-8"))


async def slice_model(
    model_path: Path,
    original_filename: str,
    options: SliceOptions,
    printer_status: PrinterStatus,
) -> SliceJobResponse:
    settings.ensure_dirs()
    job_id = uuid.uuid4().hex[:12]
    job_dir = settings.jobs_dir / job_id
    job_dir.mkdir(parents=True, exist_ok=True)

    # Determine loaded toolhead materials & colors from live U1 status
    slot_materials = [t.material for t in printer_status.toolheads] or ["PLA"] * 4
    slot_colors = [t.color_hex for t in printer_status.toolheads] or ["#222222", "#F5F5F5", "#E53935", "#1E88E5"]
    if options.material and 0 <= options.toolhead < len(slot_materials):
        slot_materials[options.toolhead] = options.material.upper()

    selected_material = slot_materials[options.toolhead] if options.toolhead < len(slot_materials) else "PLA"

    machine_json, process_json, filament_jsons = build_job_profiles(
        job_dir,
        quality=options.quality,
        supports=options.supports,
        infill=options.infill,
        slot_materials=slot_materials,
    )

    output_3mf = job_dir / "output.gcode.3mf"
    cmd = [
        settings.orca_bin,
        "--datadir",
        str(settings.orca_datadir),
        "--load-settings",
        f"{machine_json};{process_json}",
        "--load-filaments",
        ";".join(str(p) for p in filament_jsons),
        "--filament-colour",
        ";".join(slot_colors[:4]),
        "--load-filament-ids",
        str(options.toolhead + 1),  # OrcaSlicer CLI uses 1-based slot IDs
        "--arrange",
        "1",
        "--orient",
        "1" if options.auto_orient else "0",
        "--slice",
        "1",
        "--export-3mf",
        str(output_3mf),
    ]
    if options.copies > 1:
        cmd.extend(["--repetitions", str(options.copies)])
    cmd.append(str(model_path))

    proc = await asyncio.create_subprocess_exec(
        *cmd,
        stdout=asyncio.subprocess.PIPE,
        stderr=asyncio.subprocess.PIPE,
    )
    try:
        stdout_b, stderr_b = await asyncio.wait_for(
            proc.communicate(), timeout=settings.slice_timeout_seconds
        )
    except asyncio.TimeoutError:
        proc.kill()
        raise RuntimeError(f"OrcaSlicer Zeitüberschreitung nach {settings.slice_timeout_seconds}s.")

    stdout = stdout_b.decode("utf-8", errors="replace")
    stderr = stderr_b.decode("utf-8", errors="replace")
    (job_dir / "slicer.log").write_text(f"CMD: {' '.join(cmd)}\n\nSTDOUT:\n{stdout}\n\nSTDERR:\n{stderr}\n", encoding="utf-8")

    if proc.returncode != 0 or not output_3mf.exists():
        tail = (stderr or stdout).strip().splitlines()[-8:]
        raise RuntimeError("OrcaSlicer fehlgeschlagen: " + " | ".join(tail))

    # Extract G-code, thumbnail PNG, and slice_info.config from .gcode.3mf
    stem = sanitize_filename(Path(original_filename).stem)
    gcode_filename = f"{stem}_T{options.toolhead + 1}_{options.quality}.gcode"
    gcode_path = job_dir / gcode_filename
    thumb_path = job_dir / "preview.png"

    print_time_sec: int | None = None
    filament_grams: float | None = None
    warnings: list[str] = []

    with zipfile.ZipFile(output_3mf, "r") as zf:
        names = zf.namelist()
        gcode_entries = [n for n in names if n.lower().endswith(".gcode")]
        if not gcode_entries:
            raise RuntimeError("OrcaSlicer hat keinen G-Code erzeugt (Modell evtl. zu groß für 270x270x270 mm?).")
        if len(gcode_entries) > 1:
            warnings.append(f"Modell wurde auf {len(gcode_entries)} Druckplatten aufgeteilt – Platte 1 wird verwendet.")

        raw_gcode = zf.read(gcode_entries[0])

        # Thumbnail
        png_candidates = [
            n
            for n in names
            if n.startswith("Metadata/plate_") and n.lower().endswith(".png") and "small" not in n.lower() and "no_light" not in n.lower()
        ]
        if not png_candidates:
            png_candidates = [n for n in names if n.lower().endswith(".png")]
        if png_candidates:
            png_bytes = zf.read(png_candidates[0])
            thumb_path.write_bytes(png_bytes)
            raw_gcode = inject_thumbnail_comment(raw_gcode, png_bytes)

        gcode_path.write_bytes(raw_gcode)

        if "Metadata/slice_info.config" in names:
            print_time_sec, filament_grams = parse_slice_info_xml(zf.read("Metadata/slice_info.config"))

        if print_time_sec is None or filament_grams is None:
            t_sec, g_used = parse_gcode_metadata(raw_gcode.decode("utf-8", errors="ignore"))
            print_time_sec = print_time_sec or t_sec
            filament_grams = filament_grams or g_used

    response = SliceJobResponse(
        job_id=job_id,
        filename=original_filename,
        gcode_filename=gcode_filename,
        toolhead=options.toolhead,
        material=selected_material,
        quality=options.quality,
        supports=options.supports,
        infill=options.infill,
        copies=options.copies,
        print_time_sec=print_time_sec,
        print_time_text=format_duration_de(print_time_sec),
        filament_grams=filament_grams,
        thumbnail_url=f"/api/jobs/{job_id}/thumbnail" if thumb_path.exists() else None,
        warnings=warnings,
    )

    job_metadata_path(job_id).write_text(
        json.dumps(
            {
                "response": response.model_dump(),
                "gcode_path": str(gcode_path),
                "thumb_path": str(thumb_path) if thumb_path.exists() else None,
            },
            indent=2,
        ),
        encoding="utf-8",
    )
    return response
