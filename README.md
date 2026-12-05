<div align="center">

🌐 **Language / Idioma:** **English** | [🇪🇸 Español](README.es.md)

# Eggy Launcher

**A fast, lightweight, open-source automotive launcher built for Android car head units.**

Inspired by and forked from [Kesh Car](https://github.com/Kesh-2k/kesh-car-launcher), redesigned as an open-stage Toyota Yaris ("huevito") dashboard with live speedometer, animated rear-turn transition, trip recorder, FM tuner card, and expressive media controls — engineered for low-RAM `1–2 GB` Android `8.1+` head units.

[![Build](https://github.com/edilccahua/eggy-launcher/actions/workflows/build.yml/badge.svg)](https://github.com/edilccahua/eggy-launcher/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84)

![Eggy Launcher Night Mode](docs/screenshots/home-night.png)

</div>

---

## Why Eggy Launcher?

Cheap aftermarket head units (Autochips AC8227L, Jancar, XYAuto, FYT/SYU, MTCD) ship with heavy, cluttered launchers. Eggy Launcher keeps everything on one distraction-free landscape dashboard:

- **Zero external dependencies** — pure Android Views & Canvas (no AndroidX, no Jetpack Compose, no Google Play Services).
- **1.6 MB release APK** (minified with R8 + resource shrinking), **0.0% CPU at idle**, **~10.5 MB Java Heap**, and smooth `~33 FPS` highway animation (`P95 <= 8 ms` frame time).
- **No ads, no accounts, no tracking.**
- **Power-cut resilient** — persistent vehicle odometer, max speed record, and line-by-line append-only trip logging designed to survive sudden ACC/battery cuts.

---

## Features

- **Open Vehicle Stage & Speedometer:**
  - Needle-less `SweepGradient` speed arc + large numeric readout (`km/h` or `mph`) and configurable max speed limit (`120 / 150 / 200 / 300`).
  - Smooth 35-frame turn transition from parked 3/4 showroom view (with floor reflection and headlights) to straight-rear highway driving view with subtle lateral wind streaks and taillights.
  - Persistent **Total Odometer (`RECORRIDO`)** and **Recorded Max Speed (`VEL. MÁX`)** with decimal precision — tap either to edit or reset.
- **Smart Left Rail (5, 6, or 7 buttons):**
  - Default 5-button layout: **Navigation, Bluetooth, Home, All Apps, Settings** (expandable to 6 or 7 in Settings with **FM Radio**, **Trips**, or any system app).
  - Auto-detects installed navigation apps (`Organic Maps`, `Google Maps`, `Waze`, `OsmAnd`, etc.), Bluetooth dialers/audio (`autochips`, `jancar`, `syu`), and stock FM Radio (`fmradio`, `extradio`, `jancar`, `syu`).
- **Expressive Media Card & Local Fallback:**
  - Automatically follows active `MediaSession` apps (OuterTune, SmartTube, Next Player, Spotify, YouTube Music, Echo Music) with blurred album-art backdrop, accent-tinted seekable slider, and transport controls.
  - Bluetooth A2DP fallback and **local audio fallback** (plays local tracks from `0:00` with cover art when no external player or BT is active).
- **FM Radio Card:** Optional XYAuto-style frequency scale (`87.5 – 108.0 MHz`) that can be hidden to give full height to the Music Card.
- **GPS Trip Recorder (`VIAJES`):** Start, pause, resume, rename, and save trips with distance, duration, average/max speed, reverse-geocoded place names, and crash/power-loss recovery via `trip_active.log`.
- **Automatic Day / Night Theme:** Switches automatically between **OLED Night (`18:00 – 06:00`)** and **Deep Midnight Blue Day (`06:00 – 18:00`)**, or manually in Settings.
- **Autochips / Jancar Head Unit Support:** `MediaListener` brings Eggy Launcher back to the front after `autochips.intent.action.QB_POWERON` / rebind when set as default Home.

---

## Screenshots

| | |
|:-:|:-:|
| ![Night Mode](docs/screenshots/home-night.png) <br> **Night Mode (OLED Black)** | ![Day Mode](docs/screenshots/home-day.png) <br> **Day Mode (Deep Midnight Blue)** |
| ![Driving 90 km/h](docs/screenshots/driving-90.png) <br> **Highway View (90 km/h)** | ![Driving 130 km/h](docs/screenshots/driving-130.png) <br> **High Speed (130 km/h) with subtle lateral wind** |
| ![Trip Recorder](docs/screenshots/trips.png) <br> **GPS Trip Recorder & History** | ![Settings](docs/screenshots/settings.png) <br> **Settings Menu** |

---

## Customizing the Car & Animations

Eggy Launcher ships with a custom **Toyota Yaris 2008 Sedan ("huevito")** render, and supports two levels of customization:

### Option A: Quick Custom Photo (No Coding)
1. Open **Settings → Vehicle → Vehicle Image** (or long-press the car on the Home screen).
2. Choose **Pick Photo** and select any image from your device (a **transparent PNG** facing 3/4 front-left looks best).
3. Eggy Launcher automatically generates a floor reflection (`YarisStageView.makeCustomMirror`) and cross-fades cleanly when driving.

### Option B: Replacing the Built-in Sprites & 35-Frame Turn Atlas (Full Animation)
To replace the default car with your own 3D model / render while keeping the full rotation animation, replace the files in [`app/src/main/res/drawable-nodpi/`](app/src/main/res/drawable-nodpi/):

| File | Logical / Pixel Size | Purpose |
|---|---|---|
| `yaris_parked.png` | `576 × 384` px (RGBA) | Parked 3/4 front view; tires touch `y = 333` (`ART_GROUND`). |
| `yaris_parked_reflection.webp` | `457 × 232` px (RGBA) | Pre-rendered floor mirror aligned to `REFLECTION_LEFT..BOTTOM` (`58, 258, 515, 490`). |
| `yaris_driving.png` | `576 × 384` px (RGBA) | Straight-rear driving view centered horizontally, tires at `y = 333`. |
| `yaris_turn.webp` | `1946 × 960` px (RGBA) | **7 × 5 sprite atlas** (`35` transition frames, each cell `278 × 192` px, cropped from `320 × 214` with `FRAME_LEFT = 23`). |

#### Fine-Tuning Lights, Reflection & Plate Coordinates
All stage geometry and night lighting anchors live in [`YarisStageView.java`](app/src/main/java/io/github/kesh2k/keshcar/YarisStageView.java):
- **Canvas & Ground Line:** `ART_WIDTH = 576`, `ART_HEIGHT = 384`, `ART_GROUND = 333`, `PARKED_BODY_TOP = 67`.
- **Atlas Grid:** `ATLAS_COLUMNS = 7`, `ATLAS_FRAMES = 35`, `CELL_WIDTH = 278`, `CELL_HEIGHT = 192`, `FRAME_LEFT = 23`.
- **Headlights & Taillights:** `FRONT_LAMPS` (poses `0.0 → 0.61`) and `REAR_LAMPS` (poses `0.365 → 1.0`).
- **License Plate Illumination:** `PLATE_CORNERS` defines the 4-point quad `[tlX, tlY, trX, trY, brX, brY, blX, blY]` for the rear poses.
- **Parked Reflection & Floor Ovals:** `REFLECTION_LEFT/TOP/RIGHT/BOTTOM`, `REFLECTED_HEADLIGHTS`, and the tire shadow coordinates inside `drawParkedFloor()`.

---

## Install & Permissions

1. Download or build the APK (`assembleDebug` or signed `assembleRelease`) and install it on your head unit.
2. Set **Eggy Launcher** as your default **Home app** (*Settings → Apps → Default apps → Home app*).
3. Grant permissions from **Settings → Permissions** inside the launcher or via ADB:

```sh
P=io.github.edilccahua.eggylauncher
adb shell pm grant $P android.permission.ACCESS_FINE_LOCATION
adb shell cmd notification allow_listener $P/io.github.kesh2k.keshcar.MediaListener
adb shell cmd package set-home-activity $P/io.github.kesh2k.keshcar.Home
adb shell appops set $P SYSTEM_ALERT_WINDOW allow   # optional (auto-foreground on ACC power-on)
```

---

## Building from Source

Requires **JDK 17** and **Android SDK 34**:

```sh
./gradlew --no-daemon assembleDebug
# Or release build (uses KESHCAR_KEYSTORE* env vars if set):
./gradlew --no-daemon assembleRelease
```

---

## Acknowledgments & License

- **Forked from [Kesh Car Launcher](https://github.com/Kesh-2k/kesh-car-launcher) by [Kesh-2k](https://github.com/Kesh-2k).** Huge thanks for creating such a clean, dependency-free, fast foundation for low-spec Android car head units.
- Licensed under the **MIT License** — see [LICENSE](LICENSE).
