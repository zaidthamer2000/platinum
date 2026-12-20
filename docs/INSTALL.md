# Install on a phone

## Get the APK
Preferred: build it on GitHub – see [GITHUB_BUILD.md](GITHUB_BUILD.md) – and download the artifact **PlatinumM50Remote-debug-apk**.

(Optional, if you have a PC with JDK 17 and the Android SDK: `./gradlew testDebugUnitTest assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`; first run `scripts/bootstrap-gradle-wrapper.sh` if `gradle-wrapper.jar` is absent.)

## Install
1. Unzip the downloaded artifact; copy `app-debug.apk` to the phone (USB, cloud drive, messaging to yourself).
2. On the phone open the file. Android asks to allow installs from that source (Files / Chrome …) – allow it.
3. Install. The app is a debug build signed with a debug key; Play Protect may warn about an unknown developer – this is expected for a self-built APK.
4. Alternative with USB debugging: `adb install -r app-debug.apk`.

## First start
- POCO M5s: Settings (gear) › **IR hardware** should read "IR emitter detected" with carrier ranges.
- Realme 14 Pro+: it will report no IR emitter. Build the bridge ([ESP32_SETUP.md](ESP32_SETUP.md)), then Settings › Communication mode › Bluetooth IR bridge › grant Bluetooth permission › Scan › Connect.
- Bluetooth permissions are requested only when you open the bridge section, never at start-up.

## Updating / removing
Install a newer APK over the old one (same signing key keeps your data). Uninstalling deletes the command database – **export it first** (Settings › Edit, export & import commands › Export file).
