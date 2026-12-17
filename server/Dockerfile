FROM ubuntu:24.04

ENV DEBIAN_FRONTEND=noninteractive \
    PYTHONUNBUFFERED=1 \
    ORCA_VERSION=v2.5.4 \
    ORCA_APPIMAGE_NAME=OrcaSlicer_Linux_AppImage_Ubuntu2404_V2.5.4.AppImage

# System dependencies for Python 3.12 + headless OrcaSlicer AppImage (OpenGL/GTK/xvfb libs)
RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates \
    curl \
    python3 \
    python3-pip \
    python3-venv \
    xvfb \
    libgl1 \
    libglu1-mesa \
    libegl1 \
    libxkbcommon0 \
    libgtk-3-0 \
    libwebkit2gtk-4.1-0 \
    libgstreamer1.0-0 \
    libgstreamer-plugins-base1.0-0 \
    libsecret-1-0 \
    libnotify4 \
    libnss3 \
    libasound2t64 \
    libgomp1 \
    libcurl4 \
    libdbus-1-3 \
    libexpat1 \
    libfontconfig1 \
    libfreetype6 \
    libx11-6 \
    libxext6 \
    libxrender1 \
    libxtst6 \
    libxi6 \
    && rm -rf /var/lib/apt/lists/*

# Download and extract official OrcaSlicer Linux x86_64 AppImage (no FUSE needed inside Docker)
WORKDIR /tmp
RUN curl -fsSL \
      "https://github.com/OrcaSlicer/OrcaSlicer/releases/download/${ORCA_VERSION}/${ORCA_APPIMAGE_NAME}" \
      -o orcaslicer.AppImage && \
    chmod +x orcaslicer.AppImage && \
    ./orcaslicer.AppImage --appimage-extract && \
    mv squashfs-root /opt/orcaslicer && \
    rm -f orcaslicer.AppImage

# Create a wrapper so headless slicing always has a virtual display and finds the binary
RUN printf '#!/usr/bin/env bash\nset -euo pipefail\nexport LD_LIBRARY_PATH="/opt/orcaslicer/usr/lib:/opt/orcaslicer/lib:${LD_LIBRARY_PATH:-}"\nBIN="/opt/orcaslicer/bin/orca-slicer"\n[ -x "$BIN" ] || BIN="/opt/orcaslicer/usr/bin/orca-slicer"\n[ -x "$BIN" ] || BIN="/opt/orcaslicer/AppRun"\nexec xvfb-run -a "$BIN" "$@"\n' \
      > /usr/local/bin/orca-slicer-headless && \
    chmod +x /usr/local/bin/orca-slicer-headless

WORKDIR /app
COPY requirements.txt .
RUN python3 -m venv /opt/venv && \
    /opt/venv/bin/pip install --no-cache-dir -r requirements.txt

ENV PATH="/opt/venv/bin:${PATH}" \
    ORCA_BIN="/usr/local/bin/orca-slicer-headless" \
    ORCA_RESOURCES="/opt/orcaslicer/resources" \
    DATA_DIR="/data"

COPY app ./app

RUN mkdir -p /data/uploads /data/imports /data/jobs /data/profiles /data/orca_datadir

EXPOSE 8090

CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8090"]
