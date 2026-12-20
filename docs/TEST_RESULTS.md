# Test results – what is verified and what is not

## Executed in the authoring environment (no Android SDK, no Gradle, no network)
| Check | Result |
|---|---|
| Independent Python re-implementation of NEC encoding and bridge framing vs. the numbers asserted in `IrEncoderTest` / `BridgeProtocolTest` (67 entries, 67 980 µs for A=00/C=00, bit order, `A5 01 01 08 00 70 94 …` frames) | Passed |
| Balanced braces/parentheses in all 37 Kotlin files | Passed |
| Static check: every `com.zaid…` import resolves to a declaration; no project symbol used from another package without an import | Passed (6 reported items were false positives: comments, strings, fully-qualified names) |
| `.github/workflows/*.yml` parse as YAML; triggers/jobs as intended | Passed |
| `gradlew` POSIX syntax (`sh -n`) and behaviour: reaches the JVM, clear error when the JAR is missing, resolves symlinks / other working directories | Passed (with a dummy JAR; real Gradle not launched) |
| Referenced paths (APK `app/build/outputs/apk/debug/app-debug.apk`, test-report paths, firmware path used by tests, script path) exist or are produced by the build as expected | Checked by inspection |

## NOT executed (stated plainly)
| Item | Why | How it gets verified |
|---|---|---|
| Kotlin compilation, Gradle configuration, `assembleDebug` | no compiler/SDK/network here | first GitHub Actions run |
| The 101 JUnit tests (`testDebugUnitTest`) | same | GitHub Actions run; failures upload `unit-test-reports` |
| Gradle wrapper bootstrap script | needs Gradle + network | GitHub Actions run |
| Physical IR tests (POCO M5s ↔ soundbar) | no hardware | docs/IR_TESTING.md, table H1–H8 |
| BLE bridge tests and ESP32 firmware | no hardware | docs/ESP32_SETUP.md, table E1–E9 |

## What the 101 unit tests cover (when they run)
| File | Focus |
|---|---|
| `IrEncoderTest` | NEC bit order/complement/timing, extended NEC, repeat parsing, carrier validation, `prepare` |
| `CommandValidatorTest` | IR transmission validation (ranges, raw limits, repeat specs, unknown buttons), hex parsing, editor draft model (invalid input, unchanged edit keeps verification, changed edit loses it) |
| `ImportExportTest` | import parsing (malformed, oversize, forged `verified`, per-entry rejection), restore vs unverified import, **real file storage** in a temp folder: persistence across restart, corrupt file fallback, reset, export→import round-trip, CSV test matrix |
| `CommandDatabaseTest` | seed (23 buttons, none verified), JSON round-trip, tamper handling, transport selection, UI state |
| `TransportTest` | **unsupported IR device** (no emitter), carrier outside hardware range, hardware exceptions, invalid commands never reach hardware, repeat frames; **BLE logic**: chunking, ack/timeout/error/disconnect mapping, firmware-compatibility check, reconnect back-off |
| `BridgeProtocolTest` | exact frame bytes, clamping, ack parsing |
| `FirmwareConsistencyTest` | reads `bridge_esp32.ino` and checks UUIDs, frame constants, protocol version and buffer sizes match the app |
| `RemoteControllerTest` | no-code/unusable-transport blocking, duplicate-tap debounce, hold/repeat rules, native bridge hold, sweep engine |

## Not covered by automated tests
Compose UI rendering, `ConsumerIrManager` and GATT glue code (thin wrappers over the tested logic), real BLE timing. These need a device.
