from __future__ import annotations

import json
from pathlib import Path
from typing import Any

from .config import settings
from .models import QualityPreset, SupportPreset

PROCESS_PRESET_MAP: dict[QualityPreset, str] = {
    "fast": "0.28 Extra Draft @Snapmaker U1 ({nozzle} nozzle).json",
    "standard": "0.20 Standard @Snapmaker U1 ({nozzle} nozzle).json",
    "fine": "0.12 Fine @Snapmaker U1 ({nozzle} nozzle).json",
}

FILAMENT_PRESET_MAP: dict[str, str] = {
    "PLA": "Generic PLA @U1 {nozzle} nozzle.json",
    "PETG": "Generic PETG @U1 {nozzle} nozzle.json",
    "TPU": "Generic TPU @U1 {nozzle} nozzle.json",
    "ABS": "Snapmaker ABS @U1.json",
    "ASA": "Snapmaker ASA @U1.json",
}


def _profile_search_dirs(category: str) -> list[Path]:
    """User overrides in /data/profiles/<category> win over bundled OrcaSlicer profiles."""
    dirs = [
        settings.profiles_dir / category,
        settings.orca_resources / "profiles" / "Snapmaker" / category,
        settings.orca_resources / "profiles" / "BBL" / category,
        settings.orca_resources / "profiles" / "OrcaFilamentLibrary" / category,
    ]
    return [d for d in dirs if d.exists()]


def _find_profile_by_name(category: str, name_or_filename: str) -> Path:
    candidates = [name_or_filename]
    if not name_or_filename.endswith(".json"):
        candidates.append(f"{name_or_filename}.json")

    for directory in _profile_search_dirs(category):
        for candidate in candidates:
            direct = directory / candidate
            if direct.exists():
                return direct
        # Fallback: match internal "name" field in JSON files
        for json_file in directory.glob("*.json"):
            try:
                data = json.loads(json_file.read_text(encoding="utf-8"))
                if data.get("name") == name_or_filename:
                    return json_file
            except Exception:
                continue

    raise FileNotFoundError(
        f"OrcaSlicer-Profil '{name_or_filename}' in Kategorie '{category}' nicht gefunden."
    )


def resolve_and_flatten_profile(
    category: str, name_or_filename: str, _visited: set[str] | None = None
) -> dict[str, Any]:
    """Recursively resolves OrcaSlicer 'inherits' chains into a single flat JSON dict."""
    visited = set(_visited or ())
    path = _find_profile_by_name(category, name_or_filename)
    key = str(path.resolve())
    if key in visited:
        return {}
    visited.add(key)

    data: dict[str, Any] = json.loads(path.read_text(encoding="utf-8"))
    parent_name = data.get("inherits")
    if isinstance(parent_name, str) and parent_name.strip():
        try:
            base = resolve_and_flatten_profile(category, parent_name.strip(), visited)
        except FileNotFoundError:
            base = {}
        merged = {**base, **data}
        merged.pop("inherits", None)
        merged["from"] = "User"
        return merged

    data.pop("inherits", None)
    data["from"] = "User"
    return data


def build_job_profiles(
    job_dir: Path,
    *,
    quality: QualityPreset,
    supports: SupportPreset,
    infill: int,
    slot_materials: list[str],
    nozzle_size: str | None = None,
) -> tuple[Path, Path, list[Path]]:
    """Writes flattened machine, process, and 4 filament JSON profiles into job_dir."""
    nozzle = nozzle_size or settings.nozzle_size
    profiles_out = job_dir / "profiles"
    profiles_out.mkdir(parents=True, exist_ok=True)

    # 1. Machine profile (Snapmaker U1)
    machine_name = f"Snapmaker U1 ({nozzle} nozzle).json"
    machine_data = resolve_and_flatten_profile("machine", machine_name)
    machine_path = profiles_out / "machine.json"
    machine_path.write_text(json.dumps(machine_data, indent=2), encoding="utf-8")

    # 2. Process profile + KISS overrides (infill + tree supports)
    process_name = PROCESS_PRESET_MAP[quality].format(nozzle=nozzle)
    process_data = resolve_and_flatten_profile("process", process_name)
    process_data["sparse_infill_density"] = f"{infill}%"
    if supports == "auto":
        process_data["enable_support"] = "1"
        process_data["support_type"] = "tree(auto)"
        process_data["support_on_build_plate_only"] = "1"
    else:
        process_data["enable_support"] = "0"

    process_path = profiles_out / "process.json"
    process_path.write_text(json.dumps(process_data, indent=2), encoding="utf-8")

    # 3. Four filament profiles (one per U1 toolhead slot)
    filament_paths: list[Path] = []
    padded = (slot_materials + ["PLA", "PLA", "PLA", "PLA"])[:4]
    for idx, raw_mat in enumerate(padded):
        mat_key = (raw_mat or "PLA").strip().upper()
        matched_key = next((k for k in FILAMENT_PRESET_MAP if k in mat_key), "PLA")
        filament_name = FILAMENT_PRESET_MAP[matched_key].format(nozzle=nozzle)
        try:
            fil_data = resolve_and_flatten_profile("filament", filament_name)
        except FileNotFoundError:
            fil_data = resolve_and_flatten_profile("filament", FILAMENT_PRESET_MAP["PLA"].format(nozzle=nozzle))
        fil_path = profiles_out / f"filament_{idx}.json"
        fil_path.write_text(json.dumps(fil_data, indent=2), encoding="utf-8")
        filament_paths.append(fil_path)

    return machine_path, process_path, filament_paths
