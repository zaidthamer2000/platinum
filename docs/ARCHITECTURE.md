# Architecture

Single module, MVVM + clean layering, no DI framework, no network, no background services.

```
ui/            Compose screens, MainViewModel (state = UiState StateFlow)
domain/        RemoteButton, IrCommand, IrEncoder (NEC + raw, prepare()), CommandValidator, CommandDraft (editor model), CarrierValidator, RemoteController (press/hold/debounce logic, Android-free)
discovery/     SweepEngine (NEC code-space walker), candidate model
transport/     RemoteTransport  <-  DirectIrTransport(IrHardware)  [AndroidIrHardware = ConsumerIrManager]
                                 <-  BluetoothBridgeTransport (GATT glue) -> BridgeSender(BridgeLink) + BridgeProtocol (wire format)
               BridgeSupport: ack/error mapping, firmware compatibility, reconnect policy (pure, unit-tested)
data/          CommandRepository (commands.json + tests.jsonl in app-private storage), CommandImport (validating importer), AppPrefs (SharedPreferences: mode, bridge address, default carrier)
```

Why JSON files + SharedPreferences instead of Room/DataStore: the data is ~23 rows; this avoids KSP/annotation processing and extra dependencies. The repository interface allows swapping to Room later.

## Truthfulness rules enforced in code
- `IrCommand` constructor rejects `verified = true` unless the command has a code *and* confidence is `USER_CONFIRMED`.
- The JSON reader downgrades any file that claims `verified` without those conditions.
- Seed database has all 23 buttons, no codes, nothing verified.
- `SendOutcome.Transmitted` / `BridgeAcknowledged` mean "emitted", never "soundbar reacted". UI text says "soundbar response not confirmed".
- Only the user, in Signal testing, can promote a candidate to verified.

## Press handling (RemoteController)
1. No stored code → event `Blocked`, nothing transmitted.
2. No usable transport → `Blocked`.
3. Same button within 150 ms → ignored (duplicate protection).
4. First frame is sent non-cancellably (quick taps always complete a frame).
5. Hold: only for VOL/BASS/TREBLE and only when the stored command has a *user-tested* repeat pattern. After a 350 ms hold delay: direct IR repeats the NEC repeat frame every `repeatIntervalMs` (108 ms default) from the app; the bridge schedules repeats itself (`START_REPEAT`/`STOP_REPEAT`) and stops on disconnect.

## Direct IR timing
`ConsumerIrManager.transmit(carrier, pattern)`; NEC frame = 9000/4500 header, 560 µs marks, 560/1690 µs spaces, 560 µs stop mark (67 entries, ~67 ms); repeat frame 9000/2250/560. Carrier validated against `getCarrierFrequencies()`; an unsupported carrier fails with an explicit message instead of silently changing frequency.

## BLE bridge
Service `7b9a0001-5d3c-4f6e-9a0b-2c1d8e4f6a10`; characteristics: command (write), status (notify), info (read: protocol version, fw major/minor). Frames are chunked to MTU-3 bytes, written with response, and acknowledged by a status notification. Full byte layout in `BridgeProtocol.kt`. "Pairing" = choose a device once; the address is saved and re-connected at start-up only if permissions are already granted. Automatic mid-session reconnect is not implemented (use *Reconnect*).

## Dependencies
Compose (BOM), Material 3, material-icons-core, activity-compose, lifecycle-viewmodel-compose, core-ktx, coroutines. Tests: JUnit 4, coroutines-test, org.json. Versions were chosen from the author's knowledge and may be superseded – accept Android Studio's upgrade suggestions.

## Validation chain
`CommandValidator` is applied (1) when the editor builds a command (`CommandDraft`), (2) for every imported entry (`CommandImport`), and (3) immediately before transmission (`IrEncoder.prepare`, used by both transports). An invalid command can be stored only as "no code" and can never reach the IR LED or the bridge.

## Import / export
Export = JSON array via the system file picker. Import parses and validates first and shows a confirmation dialog: *Restore backup* keeps `verified` flags only for entries that are internally consistent (code + user-confirmed), *Import as unverified* downgrades everything to candidates that must be re-tested.

## Bridge reconnection
`MainViewModel` watches the bridge status; an unexpected drop (not a user disconnect) triggers `ReconnectPolicy` (2 s, 5 s, 10 s, then stop). Connecting on purpose suppresses it. At start-up the last bridge is contacted once, only if Bluetooth permission is already granted.

## Testability seams
`IrHardware` (fake in tests), `BridgeLink` (fake in tests), `RemoteTransport` (fake in tests), `CommandRepository` (in-memory fake and real file-backed implementation in a temp folder).
