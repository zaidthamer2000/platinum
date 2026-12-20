# Hardware compatibility report

| Device | Role | IR emitter | Status |
|---|---|---|---|
| POCO M5s | test device | Yes (stated by the owner; the app re-checks with `hasIrEmitter()`) | Direct IR mode. Carrier ranges are read at runtime and shown in Settings › IR hardware – not known in advance. |
| Realme 14 Pro+ (Android 16) | main device | No (stated by the owner) | Needs the ESP32 BLE bridge. Runtime permissions: BLUETOOTH_SCAN + BLUETOOTH_CONNECT (requested only when you open bridge settings). |
| Platinum PTSB-120TR M50 | target | IR receiver on PCB (stated by the owner) | Carrier/protocol unknown until discovered. |

Notes
- Bluetooth *audio* pairing with the soundbar cannot carry remote commands; the Realme cannot emit IR through its Bluetooth radio. The bridge is a separate device.
- Some phones report no or odd carrier ranges; with none reported the app still attempts the transmit and surfaces any error.
- IR window location differs per phone (usually the top edge). Aim at the soundbar's receiver, 20–50 cm away, dim ambient IR (no direct sun).
- Minimum Android 8.0 (API 26); compile/target SDK 36 (Android 16).

## ESP32 bridge
Parts, wiring, flashing and the hardware test checklist: [ESP32_SETUP.md](ESP32_SETUP.md). The reference firmware is untested on hardware.
