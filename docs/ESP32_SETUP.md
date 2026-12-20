# ESP32 IR bridge setup

> **Status:** `firmware/bridge_esp32/bridge_esp32.ino` is a reference implementation. It has **not been compiled, flashed or tested on hardware** by the author. The app side of the protocol is unit-tested, and a test checks that the UUIDs, frame constants and buffer sizes in the sketch agree with the app – that proves consistency of the text, not that the firmware works.

## Parts
- ESP32 dev board (classic ESP32 with BLE, e.g. ESP32-DevKitC; ESP32-S3/C3 should also work but are untested)
- 940 nm IR LED (e.g. TSAL6100 or similar), ideally 2, aimed the same way
- NPN transistor (2N2222 / BC337 or similar)
- 1 kΩ resistor (base), 47–100 Ω resistor (LED current limit)
- USB power (5 V)

## Wiring
```
ESP32 GPIO4 ──[1 kΩ]── transistor BASE
transistor EMITTER ── GND
5 V (VIN/USB) ──[47–100 Ω]── IR LED anode
IR LED cathode ── transistor COLLECTOR
```
Common ground between ESP32, transistor and supply. Do not drive the LED directly from the GPIO – range will be poor. Change `IR_PIN` in the sketch if you use another pin.

## Flash (Arduino IDE)
1. Install ESP32 board support, then libraries **NimBLE-Arduino 1.4.x** and **IRremoteESP8266**.
2. Open `bridge_esp32.ino`, board *ESP32 Dev Module*, upload.
3. The device advertises as `M50-IR-Bridge` with service UUID `7b9a0001-5d3c-4f6e-9a0b-2c1d8e4f6a10`.

(PlatformIO: `pio run --project-dir firmware/bridge_esp32 -t upload`. NimBLE-Arduino 2.x changed callback signatures – stay on 1.4.x or adapt the sketch.)

## Protocol (v1) in short
Service `…0001`; characteristics `…0002` command (write), `…0003` status (notify), `…0004` info (read: protocol, fw major, fw minor). Frames: `A5 | version | type | len(u16 LE) | body`; types `01` send raw, `03` start repeat, `04` stop repeat. Status notification `[0x80|type, code]`, code `0` = emitted, `1` bad header/version, `2` malformed/unknown. The app refuses a bridge whose info characteristic reports a different protocol version. Full layout: `app/src/main/java/com/zaid/platinumm50remote/transport/BridgeProtocol.kt`.

Safety behaviour in the firmware: repeating stops on BLE disconnect and after 10 s regardless.

## Using it
Settings › Communication mode › Bluetooth IR bridge → Grant Bluetooth permission → Scan for bridge → tap the device. The address is saved; the app reconnects at start-up (if permission was already granted) and after an unexpected loss (3 attempts: 2 s, 5 s, 10 s; then use **Reconnect**). "Connected" means the BLE link and compatible firmware; "emitted by bridge" means the ESP32 acknowledged driving its LED – never that the soundbar reacted.

Place the bridge in line of sight of the soundbar's IR receiver, 0.2–3 m.

## Hardware test checklist (all unverified)
| # | Test | Expected |
|---|---|---|
| E1 | Sketch compiles (optionally: Actions › ESP32 firmware compile check) | no errors |
| E2 | Phone scan finds `M50-IR-Bridge` | listed with RSSI |
| E3 | Connect | status "Connected"; wrong/older firmware shows an explicit incompatibility error |
| E4 | Send a code known-good from the POCO test | soundbar reacts; app says "emitted by bridge … response not confirmed" |
| E5 | Hold VOL+ | repeats while held; stops on release |
| E6 | Switch the ESP32 off while connected | banner "Bridge lost – reconnecting…", then failure message after 3 tries |
| E7 | Switch it back on, press Reconnect | reconnects |
| E8 | Deny Bluetooth permission | app stays usable; scan refused with explanation |
| E9 | Check IR LED with a phone camera | LED glows (violet-white) when sending |
