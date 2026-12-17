# SNU1 – Minimalistische Android-App & OrcaSlicer-Bridge für den Snapmaker U1

**SNU1** ist ein bewusst simples (KISS) Setup für zwei Pixel 9 + euren **Snapmaker U1** (`192.168.1.67`) und den Heimserver **tilda** (Ubuntu 26.04, x86_64, Docker).

```text
[ Pixel 9 (SNU1 App) ]  ──WLAN──▶  [ tilda (Docker :8090) ]  ──WLAN──▶  [ Snapmaker U1 (192.168.1.67) ]
  • Teilen-Ziel (Link/Datei)         • OrcaSlicer v2.5.4 CLI              • Moonraker API (:7125)
  • .stp/.step/.stl/.3mf/.zip        • Thingiverse & Printables           • 4 Toolheads (T1–T4)
  • Vorschau & 1-Klick-Druck         • Snapmaker U1 Profile
```

---

## 1. Server auf **tilda** starten (Docker)

```bash
git clone https://github.com/snoo-snoo/SNU1.git
cd SNU1/server
cp .env.example .env
```

In `.env` prüfen bzw. ergänzen:
```env
PRINTER_URL=http://192.168.1.67:7125
THINGIVERSE_TOKEN=dein_kostenloser_app_token
SERVER_PORT=8090
```

> **Thingiverse-Token (einmalig, 1 Minute):** Auf https://www.thingiverse.com/apps → *Create an App* → *Desktop App* → den erzeugten **App Token** in `.env` eintragen. Printables-Links und lokale `.stp`/`.stl`/`.3mf`/`.zip`-Dateien funktionieren auch ohne Token.

Container bauen & starten:
```bash
docker compose up -d --build
```

Kurz im Browser prüfen: `http://tilda:8090` (oder `http://<IP-von-tilda>:8090`).

*(Optional: Eigene angepasste OrcaSlicer-JSON-Profile können unter `server/data/profiles/{machine,process,filament}/` abgelegt werden und überschreiben dann automatisch die integrierten Snapmaker-U1-Standardprofile.)*

---

## 2. **SNU1**-App auf beiden Pixel 9 installieren

### Option A: Fertige APK aus GitHub Actions laden
1. Im Repo oben auf **Actions → Build SNU1 → letzter Lauf → Artifacts → `SNU1-apk`** klicken und `app-debug.apk` herunterladen.
2. Auf beiden Pixel 9 öffnen & installieren (*„Aus dieser Quelle zulassen“* aktivieren).

### Option B: Lokal bauen
```bash
cd android
gradle assembleDebug
# APK liegt unter: android/app/build/outputs/apk/debug/app-debug.apk
```

### Einmalige Einrichtung in der App
1. App **SNU1** öffnen → oben rechts auf das **Zahnrad** tippen.
2. Server-Adresse eintragen (Standard: `http://tilda:8090` oder IP von `tilda`, z. B. `http://192.168.1.XX:8090`).
3. Oben erscheint **`● U1 bereit`** und die 4 geladenen Filamente (`T1–T4`) werden live vom Snapmaker U1 angezeigt.

---

## 3. Alltag (3 Klicks zum Druck)

* **Thingiverse / Printables:** Im Browser auf **Teilen → SNU1** tippen *(oder Link kopieren und einfügen)*.
* **Eigene CAD-Dateien (`.stp`, `.step`, `.stl`, `.3mf`, `.obj`, `.zip`):** Direkt über **Datei öffnen** oder aus Downloads/WhatsApp/Drive an **SNU1** teilen.
* **Optionen:** Toolhead (`T1–T4`), Qualität (`Schnell 0.28` / `Standard 0.20` / `Fein 0.12`), Stützen (`Aus` / `Auto Tree`), Infill & Kopien wählen → **Mit OrcaSlicer slicen**.
* **Prüfen & drucken:** Vorschaubild, Druckzeit & Gramm prüfen → **Nur senden** oder **Jetzt drucken** (mit Sicherheitsfrage *„Druckbett frei?“*).

---

## Voraussetzungen am Snapmaker U1
* Am Touchscreen unter **Settings → LAN Mode** den LAN-Modus aktivieren, damit Moonraker unter `http://192.168.1.67:7125` erreichbar ist.
