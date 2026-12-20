# PLATINUM M50 REMOTE – ZAID EDITION

Android replacement remote for the **Platinum PTSB-120TR M50** 120 W soundbar (original remote lost).
Kotlin · Jetpack Compose · Material 3 · MVVM. Works offline, no account, no network access.

> **Status in one paragraph.** The source, UI, IR/BLE transports, command editor, import/export, tests, ESP32 reference firmware and a GitHub Actions build are all in this repository. **No IR code for this soundbar is known or verified yet** – every button starts as "no code" and becomes usable only after you discover it with the built-in tools and confirm, by watching the soundbar, that it reacted. The project has **never been compiled or run by its author** (no Android toolchain was available when it was written); the first GitHub Actions run is the first real build. See [docs/KNOWN_LIMITATIONS.md](docs/KNOWN_LIMITATIONS.md).

## What it does
- Reproduces the original remote (POWER, MUTE, PAIR, INPUT, LUM, RESET, REPEAT, STOP, VOL±, PREV, PLAY/PAUSE, NEXT, −10, +10, TREBLE±, BASS±, MUSIC, MOVIE, NEWS, 3D).
- **Direct IR** transport for phones with an IR blaster (`ConsumerIrManager`), with hardware/carrier detection and a clear message on phones without IR.
- **Bluetooth IR bridge** transport (BLE → ESP32 → IR LED) for phones without IR.
- **Signal testing:** NEC code-space sweep, manual NEC / NEC-extended / raw candidates, hold test, a test matrix log. Nothing is "verified" without your physical confirmation.
- **Command editor**, JSON **export / import**, configurable IR carrier frequency (38 kHz is only a hypothesis).
- Duplicate-tap protection, hold-to-repeat only where a repeat was tested, truthful status text ("transmitted – soundbar response not confirmed").

## Supported devices
| Device | Role | How it talks to the soundbar |
|---|---|---|
| POCO M5s (IR blaster) | IR test device | Direct IR |
| Realme 14 Pro+ (Android 16, **no IR emitter**) | main phone | Needs the external ESP32 bridge |
| Any Android 8.0+ (API 26+) phone | – | Direct IR if it has an emitter, otherwise bridge |

**Why the Realme needs a bridge:** infrared needs an IR LED. The Realme 14 Pro+ has none, and Bluetooth is a radio, not infrared – a Bluetooth *audio* connection to the soundbar cannot carry remote commands. The bridge is a small ESP32 + IR LED that receives commands from the phone over BLE and re-emits them as infrared. See [docs/ESP32_SETUP.md](docs/ESP32_SETUP.md).

## Build the APK with GitHub Actions (no Android Studio needed)
1. Create a new empty GitHub repository and upload **the contents** of this folder (the `.github` folder must end up at the repository root). Details: [docs/GITHUB_BUILD.md](docs/GITHUB_BUILD.md).
2. Open the **Actions** tab → **Android build** → **Run workflow** (it also runs on every push).
3. When the run finishes, open it and download **`PlatinumM50Remote-debug-apk`** from the **Artifacts** section at the bottom of the run page. Unzip it to get `app-debug.apk`.
4. Copy the APK to the phone and install it ([docs/INSTALL.md](docs/INSTALL.md)).

The workflow runs `./gradlew clean testDebugUnitTest assembleDebug`; if a test or compilation fails the run is red, the log shows why, and test reports are uploaded as `unit-test-reports`.

## Test IR on the POCO M5s
Short version (full procedure in [docs/IR_TESTING.md](docs/IR_TESTING.md)):
1. Install the APK. Settings › IR hardware must say **IR emitter detected**; note the carrier ranges.
2. Stand 20–50 cm from the soundbar, IR window of the phone aimed at its receiver.
3. Settings › Signal testing › **NEC sweep** from `0000`. Watch/listen; press **Something happened – pause** on any reaction.
4. Re-send the recent codes one by one, pick the function you observed, press **Yes**. Only then is the code stored as *verified*.
5. Settings › Commands › **Export file** to keep a backup.

## Repository layout
```
app/                      Android application (Kotlin, Compose) + unit tests
firmware/bridge_esp32/    ESP32 reference firmware (untested on hardware) + platformio.ini
.github/workflows/        android-build.yml (main), firmware-compile.yml (manual)
scripts/                  bootstrap-gradle-wrapper.sh
docs/                     INSTALL, GITHUB_BUILD, IR_TESTING, ESP32_SETUP, KNOWN_LIMITATIONS, ARCHITECTURE, ...
```

## Versions (checked against Google's release notes, not built locally)
Gradle 8.11.1 · Android Gradle Plugin 8.10.1 · Kotlin 2.1.21 · Compose BOM 2025.05.01 · JDK 17 · compileSdk/targetSdk 36 · minSdk 26.
