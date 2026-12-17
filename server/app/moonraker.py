from __future__ import annotations

import re
from pathlib import Path
from typing import Any

import httpx

from .config import settings
from .models import ControlResponse, PrinterStatus, SendJobResponse, ToolheadInfo

_HEX_RE = re.compile(r"^[0-9A-Fa-f]{6}([0-9A-Fa-f]{2})?$")
_DEFAULT_COLORS = ["#222222", "#F5F5F5", "#E53935", "#1E88E5"]


def _clean_text(value: Any) -> str | None:
    if not isinstance(value, str):
        return None
    s = value.strip()
    if not s or s.upper() == "NONE":
        return None
    return s


def _normalize_color(value: Any, fallback: str) -> str:
    if not isinstance(value, str):
        return fallback
    raw = value.strip().lstrip("#")
    if _HEX_RE.match(raw):
        return f"#{raw[:6].upper()}"
    return fallback


class MoonrakerClient:
    def __init__(self, base_url: str | None = None, api_key: str | None = None) -> None:
        self.base_url = (base_url or settings.printer_url).rstrip("/")
        self.api_key = api_key if api_key is not None else settings.printer_api_key

    def _headers(self) -> dict[str, str]:
        headers: dict[str, str] = {}
        if self.api_key:
            headers["X-Api-Key"] = self.api_key
        return headers

    def _default_toolheads(self) -> list[ToolheadInfo]:
        return [
            ToolheadInfo(
                index=i,
                label=f"T{i + 1}",
                loaded=(i == 0),
                material="PLA",
                color_hex=_DEFAULT_COLORS[i],
            )
            for i in range(4)
        ]

    async def get_status(self) -> PrinterStatus:
        query_params = [
            ("print_stats", "state,filename,print_duration,total_duration"),
            ("display_status", "progress"),
            ("virtual_sdcard", "progress"),
            ("heater_bed", "temperature,target"),
            ("extruder", "temperature,target"),
            ("extruder1", "temperature,target"),
            ("extruder2", "temperature,target"),
            ("extruder3", "temperature,target"),
            (
                "print_task_config",
                "filament_vendor,filament_type,filament_sub_type,filament_color_rgba,filament_exist",
            ),
        ]
        url = f"{self.base_url}/printer/objects/query"

        try:
            async with httpx.AsyncClient(timeout=4.0, headers=self._headers()) as client:
                resp = await client.get(url, params=query_params)
                resp.raise_for_status()
                payload = resp.json()
        except Exception as exc:
            return PrinterStatus(
                online=False,
                printer_url=self.base_url,
                state="offline",
                toolheads=self._default_toolheads(),
                error=f"Drucker nicht erreichbar: {exc}",
            )

        status = payload.get("result", {}).get("status", {})
        print_stats = status.get("print_stats") or {}
        display_status = status.get("display_status") or {}
        vsd = status.get("virtual_sdcard") or {}
        heater_bed = status.get("heater_bed") or {}
        ptc = status.get("print_task_config") or {}

        state = str(print_stats.get("state") or "standby")
        filename = _clean_text(print_stats.get("filename"))
        raw_progress = vsd.get("progress")
        if raw_progress is None:
            raw_progress = display_status.get("progress", 0.0)
        progress_pct = round(max(0.0, min(1.0, float(raw_progress or 0.0))) * 100.0, 1)

        print_duration = int(float(print_stats.get("print_duration") or 0))
        est_remaining: int | None = None
        if state in ("printing", "paused") and progress_pct > 1.0 and print_duration > 10:
            total_est = print_duration / (progress_pct / 100.0)
            est_remaining = max(0, int(total_est - print_duration))

        vendors = ptc.get("filament_vendor") if isinstance(ptc.get("filament_vendor"), list) else []
        types = ptc.get("filament_type") if isinstance(ptc.get("filament_type"), list) else []
        sub_types = ptc.get("filament_sub_type") if isinstance(ptc.get("filament_sub_type"), list) else []
        colors = ptc.get("filament_color_rgba") if isinstance(ptc.get("filament_color_rgba"), list) else []
        exists = ptc.get("filament_exist") if isinstance(ptc.get("filament_exist"), list) else []

        extruder_keys = ("extruder", "extruder1", "extruder2", "extruder3")
        toolheads: list[ToolheadInfo] = []
        for idx, ext_key in enumerate(extruder_keys):
            ext = status.get(ext_key) or {}
            loaded = bool(exists[idx]) if idx < len(exists) else (idx == 0)
            material = _clean_text(types[idx]) if idx < len(types) else None
            sub_type = _clean_text(sub_types[idx]) if idx < len(sub_types) else None
            vendor = _clean_text(vendors[idx]) if idx < len(vendors) else None
            color_hex = _normalize_color(colors[idx] if idx < len(colors) else None, _DEFAULT_COLORS[idx])

            temp = ext.get("temperature")
            target = ext.get("target")
            toolheads.append(
                ToolheadInfo(
                    index=idx,
                    label=f"T{idx + 1}",
                    loaded=loaded,
                    material=material or "PLA",
                    sub_type=sub_type,
                    vendor=vendor,
                    color_hex=color_hex,
                    temperature=round(float(temp), 1) if temp is not None else None,
                    target=round(float(target), 1) if target is not None else None,
                )
            )

        return PrinterStatus(
            online=True,
            printer_url=self.base_url,
            state=state,
            filename=filename,
            progress=progress_pct,
            print_duration_sec=print_duration,
            estimated_remaining_sec=est_remaining,
            bed_temp=round(float(heater_bed["temperature"]), 1)
            if heater_bed.get("temperature") is not None
            else None,
            bed_target=round(float(heater_bed["target"]), 1)
            if heater_bed.get("target") is not None
            else None,
            toolheads=toolheads,
        )

    async def upload_and_optionally_start(
        self, job_id: str, gcode_path: Path, remote_filename: str, start: bool
    ) -> SendJobResponse:
        upload_url = f"{self.base_url}/server/files/upload"
        async with httpx.AsyncClient(timeout=120.0, headers=self._headers()) as client:
            with gcode_path.open("rb") as fh:
                files = {"file": (remote_filename, fh, "application/octet-stream")}
                data = {"root": "gcodes", "print": "false"}
                resp = await client.post(upload_url, files=files, data=data)
                resp.raise_for_status()
                upload_json = resp.json()

            uploaded_path = (
                upload_json.get("item", {}).get("path")
                or upload_json.get("result", {}).get("item", {}).get("path")
                or remote_filename
            )

            started = False
            if start:
                start_url = f"{self.base_url}/printer/print/start"
                start_resp = await client.post(start_url, params={"filename": uploaded_path})
                start_resp.raise_for_status()
                started = True

        msg = (
            f"Hochgeladen und Druck gestartet: {uploaded_path}"
            if started
            else f"Auf Snapmaker U1 hochgeladen: {uploaded_path}"
        )
        return SendJobResponse(
            ok=True,
            job_id=job_id,
            remote_filename=uploaded_path,
            started=started,
            message=msg,
        )

    async def control_print(self, action: str) -> ControlResponse:
        if action not in ("pause", "resume", "cancel"):
            raise ValueError(f"Unbekannte Aktion: {action}")
        url = f"{self.base_url}/printer/print/{action}"
        async with httpx.AsyncClient(timeout=10.0, headers=self._headers()) as client:
            resp = await client.post(url)
            resp.raise_for_status()
        labels = {"pause": "Druck pausiert", "resume": "Druck fortgesetzt", "cancel": "Druck abgebrochen"}
        return ControlResponse(ok=True, action=action, message=labels[action])
