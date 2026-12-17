from pathlib import Path
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    printer_url: str = "http://192.168.1.67:7125"
    printer_api_key: str = ""
    thingiverse_token: str = ""
    nozzle_size: str = "0.4"
    data_dir: Path = Path("/data")
    orca_bin: str = "/usr/local/bin/orca-slicer-headless"
    orca_resources: Path = Path("/opt/orcaslicer/resources")
    slice_timeout_seconds: int = 300

    @property
    def uploads_dir(self) -> Path:
        return self.data_dir / "uploads"

    @property
    def imports_dir(self) -> Path:
        return self.data_dir / "imports"

    @property
    def jobs_dir(self) -> Path:
        return self.data_dir / "jobs"

    @property
    def profiles_dir(self) -> Path:
        return self.data_dir / "profiles"

    @property
    def orca_datadir(self) -> Path:
        return self.data_dir / "orca_datadir"

    def ensure_dirs(self) -> None:
        for d in (
            self.uploads_dir,
            self.imports_dir,
            self.jobs_dir,
            self.profiles_dir,
            self.orca_datadir,
        ):
            d.mkdir(parents=True, exist_ok=True)


settings = Settings()
