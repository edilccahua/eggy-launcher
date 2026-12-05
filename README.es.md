<div align="center">

🌐 **Idioma / Language:** [🇺🇸 English](README.md) | **Español**

# Eggy Launcher

**Launcher automotriz rápido, liviano y de código abierto para autorradios Android.**

Inspirado y basado en un fork de [Kesh Car](https://github.com/Kesh-2k/kesh-car-launcher), rediseñado en honor al Toyota Yaris ("huevito") con velocímetro nativo, transición animada al arrancar, registro de viajes, tarjeta FM y controles multimedia — optimizado para autorradios Android `8.1+` de `1–2 GB` de RAM.

[![Build](https://github.com/edilccahua/eggy-launcher/actions/workflows/build.yml/badge.svg)](https://github.com/edilccahua/eggy-launcher/actions/workflows/build.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)
![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84)

![Eggy Launcher Modo Noche](docs/screenshots/home-night.png)

</div>

---

## ¿Por qué Eggy Launcher?

Las autorradios económicas (Autochips AC8227L, Jancar, XYAuto, FYT/SYU, MTCD) traen launchers pesados o saturados. Eggy Launcher concentra lo esencial en un tablero horizontal limpio:

- **Cero dependencias externas** — Vistas y Canvas nativos de Android (sin AndroidX, sin Compose, sin Google Play Services).
- **APK Release de 1.6 MB** (minificado con R8 + `shrinkResources`), **0.0% de CPU en reposo**, **~10.5 MB de Java Heap** y animación fluida (`P95 <= 8 ms` por frame).
- **Sin anuncios, sin cuentas, sin rastreo.**
- **Resistente a cortes de batería/ACC** — odómetro total, velocidad máxima histórica y registro de viajes línea a línea (`trip_active.log`) para sobrevivir apagados bruscos del vehículo.

---

## Características principales

- **Escenario abierto y velocímetro:**
  - Arco de velocidad con degradado `SweepGradient` en un solo trazo, velocidad numérica grande (`km/h` o `mph`) y límite configurable (`120 / 150 / 200 / 300`).
  - Transición animada de 35 cuadros desde la vista 3/4 estacionado (con reflejo en el suelo y luces) hasta la vista trasera en carretera con líneas laterales sutiles de aire y luces traseras.
  - **Odómetro total (`RECORRIDO`)** y **Velocidad máxima (`VEL. MÁX`)** con décimas persistentes en ROM — toca cualquiera de los dos para editar o reiniciar.
- **Barra lateral inteligente (5, 6 o 7 botones):**
  - Por defecto 5 botones: **Ubicación, Bluetooth, Inicio, Apps, Ajustes** (ampliable a 6 o 7 desde Ajustes con **Radio FM**, **Viajes** o cualquier app del sistema).
  - Detección automática de apps de mapas (`Organic Maps`, `Google Maps`, `Waze`, `OsmAnd`, etc.), Bluetooth (`autochips`, `jancar`, `syu`) y Radio FM de fábrica.
- **Widget de Música + respaldo local:**
  - Se conecta automáticamente a cualquier app con `MediaSession` (OuterTune, SmartTube, Next Player, Spotify, YouTube Music, Echo Music) con fondo difuminado de la carátula y barra deslizable teñida con el color del álbum.
  - Respaldo para Audio Bluetooth y **música local desde `0:00`** (con carátula local cuando no hay reproductor activo).
- **Tarjeta de Radio FM:** Dial visual estilo XYAuto (`87.5 – 108.0 MHz`), ocultable desde Ajustes para dar toda la altura al reproductor.
- **Viajes GPS (`VIAJES`):** Grabar, pausar, reanudar, renombrar y guardar viajes con distancia, tiempo, promedio, máxima, nombre de lugar y recuperación ante cortes de corriente.
- **Tema Día / Noche automático:** Cambia automáticamente entre **Noche OLED (`18:00 – 06:00`)** y **Día Azul Profundo (`06:00 – 18:00`)**, o manualmente en Ajustes.
- **Soporte para autorradios Autochips / Jancar:** `MediaListener` recupera el frente tras `autochips.intent.action.QB_POWERON` cuando es el launcher predeterminado.

---

## Capturas

| | |
|:-:|:-:|
| ![Modo Noche](docs/screenshots/home-night.png) <br> **Modo Noche (Negro OLED)** | ![Modo Día](docs/screenshots/home-day.png) <br> **Modo Día (Azul Profundo)** |
| ![Conducción 90 km/h](docs/screenshots/driving-90.png) <br> **Vista en ruta (90 km/h)** | ![Conducción 130 km/h](docs/screenshots/driving-130.png) <br> **Alta velocidad (130 km/h) con aire lateral tenue** |
| ![Viajes](docs/screenshots/trips.png) <br> **Historial y grabación de Viajes** | ![Ajustes](docs/screenshots/settings.png) <br> **Menú de Ajustes** |

---

## Cómo editar el auto y las animaciones

Eggy Launcher incluye un render del **Toyota Yaris 2008 Sedán ("huevito")**, y permite personalizarlo de dos formas:

### Opción A: Foto propia desde Ajustes (sin programar)
1. Entra a **Ajustes → Vehículo → Imagen del vehículo** (o mantén presionado el auto en la pantalla principal).
2. Toca **Elegir foto** y selecciona una imagen de tu galería (recomendado **PNG con fondo transparente** en ángulo 3/4 delantero).
3. El launcher genera automáticamente el reflejo en el suelo (`YarisStageView.makeCustomMirror`) y hace transición suave al conducir.

### Opción B: Reemplazar los sprites y el atlas de 35 frames (animación completa)
Si quieres usar tu propio modelo 3D manteniendo el giro animado de 35 cuadros, reemplaza los archivos en [`app/src/main/res/drawable-nodpi/`](app/src/main/res/drawable-nodpi/):

| Archivo | Tamaño lógico / px | Función |
|---|---|---|
| `yaris_parked.png` | `576 × 384` px (RGBA) | Vista estacionado 3/4 delantero; las llantas apoyan en `y = 333` (`ART_GROUND`). |
| `yaris_parked_reflection.webp` | `457 × 232` px (RGBA) | Reflejo pre-renderizado alineado a `REFLECTION_LEFT..BOTTOM` (`58, 258, 515, 490`). |
| `yaris_driving.png` | `576 × 384` px (RGBA) | Vista trasera recta centrada horizontalmente, llantas en `y = 333`. |
| `yaris_turn.webp` | `1946 × 960` px (RGBA) | **Atlas de 7 × 5 cuadros** (`35` frames de transición de `278 × 192` px cada celda, recortado de `320 × 214` con `FRAME_LEFT = 23`). |

#### Ajuste fino de luces, reflejos y placa
Todas las coordenadas están centralizadas en [`YarisStageView.java`](app/src/main/java/io/github/kesh2k/keshcar/YarisStageView.java):
- **Lienzo y línea de suelo:** `ART_WIDTH = 576`, `ART_HEIGHT = 384`, `ART_GROUND = 333`, `PARKED_BODY_TOP = 67`.
- **Grilla del atlas:** `ATLAS_COLUMNS = 7`, `ATLAS_FRAMES = 35`, `CELL_WIDTH = 278`, `CELL_HEIGHT = 192`, `FRAME_LEFT = 23`.
- **Faros delanteros y traseros:** `FRONT_LAMPS` (poses `0.0 → 0.61`) y `REAR_LAMPS` (poses `0.365 → 1.0`).
- **Luz de placa:** `PLATE_CORNERS` define las 4 esquinas `[tlX, tlY, trX, trY, brX, brY, blX, blY]` en las poses traseras.
- **Reflejo y sombras de llantas:** `REFLECTION_LEFT/TOP/RIGHT/BOTTOM`, `REFLECTED_HEADLIGHTS` y `drawParkedFloor()`.

---

## Instalación y permisos

1. Descarga o compila el APK (`assembleDebug` o `assembleRelease` firmado) e instálalo en la autoradio.
2. Configura **Eggy Launcher** como **Launcher predeterminado** (*Ajustes → Apps → Apps predeterminadas → App de inicio*).
3. Concede los permisos desde **Ajustes → Permisos** dentro del launcher o por ADB:

```sh
P=io.github.edilccahua.eggylauncher
adb shell pm grant $P android.permission.ACCESS_FINE_LOCATION
adb shell cmd notification allow_listener $P/io.github.kesh2k.keshcar.MediaListener
adb shell cmd package set-home-activity $P/io.github.kesh2k.keshcar.Home
adb shell appops set $P SYSTEM_ALERT_WINDOW allow   # opcional (volver al frente al encender)
```

---

## Compilación

Requiere **JDK 17** y **Android SDK 34**:

```sh
./gradlew --no-daemon assembleDebug
# O release (usa variables KESHCAR_KEYSTORE* si están definidas):
./gradlew --no-daemon assembleRelease
```

---

## Agradecimientos y Licencia

- **Fork de [Kesh Car Launcher](https://github.com/Kesh-2k/kesh-car-launcher) por [Kesh-2k](https://github.com/Kesh-2k).** Muchas gracias por crear una base tan limpia, rápida y libre de dependencias para autorradios Android de bajos recursos.
- Distribuido bajo la **Licencia MIT** — ver [LICENSE](LICENSE).
