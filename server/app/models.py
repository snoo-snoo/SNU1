from __future__ import annotations

from typing import Literal
from pydantic import BaseModel, Field


class ToolheadInfo(BaseModel):
    index: int  # 0..3 (T0..T3, angezeigt als T1..T4)
    label: str  # z.B. "T1"
    loaded: bool = False
    material: str = "PLA"
    sub_type: str | None = None
    vendor: str | None = None
    color_hex: str = "#808080"
    temperature: float | None = None
    target: float | None = None


class PrinterStatus(BaseModel):
    online: bool
    printer_url: str
    state: str = "offline"  # standby, printing, paused, complete, error, offline
    filename: str | None = None
    progress: float = 0.0  # 0..100
    print_duration_sec: int = 0
    estimated_remaining_sec: int | None = None
    bed_temp: float | None = None
    bed_target: float | None = None
    toolheads: list[ToolheadInfo] = Field(default_factory=list)
    error: str | None = None


class ImportedFile(BaseModel):
    file_id: str
    filename: str
    extension: str
    size_bytes: int | None = None
    download_url: str | None = None
    local_path: str | None = None


class ImportUrlRequest(BaseModel):
    url: str


class ImportUrlResponse(BaseModel):
    source: str  # thingiverse, printables, direct
    title: str
    source_url: str
    thumbnail_url: str | None = None
    files: list[ImportedFile]


QualityPreset = Literal["fast", "standard", "fine"]
SupportPreset = Literal["none", "auto"]


class SliceOptions(BaseModel):
    toolhead: int = Field(default=0, ge=0, le=3)
    material: str | None = None  # optional override (PLA, PETG, TPU, ABS, ASA); auto from U1 if omitted
    quality: QualityPreset = "standard"
    supports: SupportPreset = "none"
    infill: int = Field(default=15, ge=5, le=100)
    copies: int = Field(default=1, ge=1, le=20)
    auto_orient: bool = True


class SliceFromImportRequest(SliceOptions):
    file_id: str


class SliceJobResponse(BaseModel):
    job_id: str
    filename: str
    gcode_filename: str
    toolhead: int
    material: str
    quality: QualityPreset
    supports: SupportPreset
    infill: int
    copies: int
    print_time_sec: int | None = None
    print_time_text: str | None = None
    filament_grams: float | None = None
    thumbnail_url: str | None = None
    warnings: list[str] = Field(default_factory=list)


class SendJobRequest(BaseModel):
    start: bool = False


class SendJobResponse(BaseModel):
    ok: bool
    job_id: str
    remote_filename: str
    started: bool
    message: str


class ControlResponse(BaseModel):
    ok: bool
    action: str
    message: str
