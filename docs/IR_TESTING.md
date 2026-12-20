# IR testing guide (POCO M5s + Platinum M50)

Everything here needs real hardware. Nothing in this repository has been run against the soundbar. **NEC at 38 kHz is only a hypothesis**; no source confirms the protocol, carrier, address or any command code for this soundbar.

## Before you start
- Install the APK on the POCO M5s. Settings › IR hardware: expect "IR emitter detected" and a list of carrier ranges. If it says no emitter, the phone (or this ROM) does not expose IR to apps – stop and report that.
- Soundbar on, volume moderate, no direct sunlight, phone 20–50 cm away with its IR window (usually the top edge) aimed at the soundbar's receiver (the small dark window on the front).
- Put the soundbar in **Bluetooth or USB** mode when testing PLAY/PAUSE, PREV, NEXT, STOP, REPEAT, ±10 – on similar soundbars these only act in those modes. Test POWER/VOL/MUTE/INPUT/BASS/TREBLE/EQ in any mode.

## Method 1 – NEC sweep (discovery)
1. Settings › Signal testing › NEC sweep. From `0000`, To `FFFF` (or a smaller range), 150 ms per code. A full sweep is 65,536 codes – roughly 4 hours at 150 ms per code (each code also takes ~70 ms to transmit); restricting to address `00` (From `0000` To `00FF`) takes about a minute.
2. Watch for **any** reaction: beep, LED change, volume step, standby, input change.
3. On a reaction press **Something happened – pause**. The last 12 codes appear. Press **Send** on each, oldest first, until one reproduces the reaction.
4. In the confirmation card choose the function you observed (e.g. VOL+), press **Yes – it did VOL+**. It is stored as *verified*. A wrong guess here becomes a wrong "verified" code – be sure.
5. For VOL/BASS/TREBLE run **Run 2 s hold test** and tick "Holding repeats the effect" only if the effect continued while the signal repeated.
6. **Resume** continues the sweep after the last sent code.

## Method 2 – manual candidates
Use *Manual candidate* (NEC / NEC ext / RAW) for codes from another source, e.g. a Flipper-IRDB / IRDB file for a soundbar with the same remote layout. Invalid input is rejected with a reason before anything is transmitted. Transmit, then confirm exactly as above.

## Method 3 – edit a button directly
Settings › Edit, export & import commands › tap a button › enter protocol/address/command (or raw timings) and carrier › **Save** (stored as *unverified*) or **Test** (transmits, then takes you to the confirmation card).

## Changing the carrier frequency
Settings › IR hardware › "Carrier for new NEC candidates". Allowed 20,000–60,000 Hz and, on direct IR, inside the ranges your phone reports. Each stored command also has its own carrier (editor). If the sweep finds nothing at 38 kHz, repeat at 36 kHz and 40 kHz.

## Recording results
Every confirm/no-reaction is logged in the test matrix (Button | Candidate | Transmitted | Physical response | Verified). Export it with Settings › Copy test matrix. Keep a database backup: Export file.

## If nothing ever reacts
See "If the sweep finds nothing" in [RESEARCH_REPORT.md](RESEARCH_REPORT.md): capture a same-model remote with a TSOP receiver, read the receiver's part number, or try other protocols as RAW. Do not conclude the app is broken before checking the phone's IR window position and the soundbar's input mode.

## Hardware-dependent tests (cannot run in CI)
| # | Test | Pass criterion |
|---|---|---|
| H1 | IR emitter detection on POCO M5s | Settings shows emitter + carrier ranges |
| H2 | Transmit reaches the soundbar | At least one sweep code produces a visible/audible reaction |
| H3 | Each verified code repeats reliably | 5/5 sends react |
| H4 | Hold/repeat for VOL/BASS/TREBLE | Effect continues while held, stops on release |
| H5 | Phone without IR (Realme) shows the unsupported banner | Amber banner on main screen, sends refused with explanation |
| H6 | Bluetooth permission denial | App stays usable, bridge section explains and offers the permission button |
| H7 | Bridge scan / connect / send / disconnect | See ESP32_SETUP.md checklist |
| H8 | Export → uninstall → reinstall → import | Same buttons verified after "Restore backup" |
