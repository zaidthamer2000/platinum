# Research report – Platinum PTSB-120TR M50 remote

Date of research: 2026-12-19. Searches performed with the web-search tool available to the authoring environment
(the build sandbox itself has no network). Toolchain versions for the build were separately checked against Google's AGP 8.10 release notes (Gradle ≥ 8.11.1, JDK 17, max API 36).. Result: **no IR protocol, carrier, address or command code for this soundbar
was found in any source.** All codes therefore have to be discovered experimentally (see Signal testing).

## Confirmed facts
| Fact | Source | Confidence |
|---|---|---|
| A "Platinum M50 PTSB120TR Sound Bar" is sold, 2.1 channel | https://uae.sharafdg.com/?p=2275904 | High |
| "Platinum Sound bar M50", 120 W output | https://www.jumbo.ae/platinum-sound-bar-m50.html | High |
| Remote buttons visible in the supplied photo: POWER, MUTE, PAIR, INPUT, LUM, RESET, REPEAT, STOP, VOL+/-, PREV, PLAY/PAUSE, NEXT, -10, +10, TREBLE+/-, BASS+/-, MUSIC, MOVIE, NEWS, 3D | user photograph | High |

## Likely findings (medium/low confidence)
| Finding | Source | Confidence |
|---|---|---|
| A "Platinum Karaoke PTSB-M50 120W Soundbar/Tower Speaker" manual exists; it lists a remote, Bluetooth/AUX/USB, and EQ presets Music/News/Movies/3D. The page looks auto-generated and says nothing about IR. Whether it is the same product as PTSB-120TR M50 is probable, not confirmed. | https://manuals.plus/asin/B088HDH43K , https://mt.manuals.plus/asin/B088HDH43K | Low–medium |
| The same physical remote layout (PAIR/INPUT/LUM/RESET/STOP/+10/TREBLE/BASS/MUSIC/MOVIE/NEWS/3D) is documented for other OEM soundbars. Their descriptions: LUM = brightness control, RESET = location retrieval, STOP and +10 only work in USB mode, NEXT works in USB/BT mode, PAIR long-press disconnects Bluetooth. Treat as *hints about behaviour*, not about codes. | https://support.boat-lifestyle.com/articles/avante-1300/avante-bar-1300/622702892b115f64864d7f05 ; also Zebronics FAQ https://zebronics.com/pages/faq-zeb-juke-bar-701grande and an Orion manual (https://cdn.shopify.com/s/files/1/0057/8938/4802/files/Orion_UM.pdf) | Medium (for behaviour), none (for codes) |

Implication: some buttons (STOP, +10, -10, REPEAT, NEXT/PREV, PLAY/PAUSE) may have **no audible/visible effect unless the soundbar is in USB or Bluetooth mode** – test them in those modes or you may wrongly conclude a code failed.

## Unverified hypotheses
1. The remote uses the NEC infrared protocol at 38 kHz (the most common for inexpensive OEM audio remotes). **No source found.** The NEC sweep tests this directly; if nothing ever reacts, the hypothesis is probably wrong (other candidates: NEC variants, Samsung32, RC5/RC6, Sony SIRC, proprietary).
2. Remote and soundbar share an 8-bit address with only the command byte changing between keys. Unverified.

## Not found / not done
- Platinum official site / official PTSB-120TR M50 manual: not located by search.
- Remote-control databases (IRDB, Flipper-IRDB, LIRC): the sandbox has no network and search returned no entry; check these manually for a soundbar with an identical remote layout – a hit would shorten discovery from hours to minutes (enter it via *Manual candidate*).
- POCO M5s IR specification and Android `ConsumerIrManager` behaviour were **not** re-researched in this session; the app checks `hasIrEmitter()` and `getCarrierFrequencies()` at runtime and reports what the phone says.
- Exact remote model number: not visible in the photo.

## If the sweep finds nothing
1. Capture the soundbar's expected signal indirectly: borrow any remote of the *same model* and record it with an IR receiver module (e.g. TSOP38238 on an ESP32 running IRremoteESP8266 `IRrecvDumpV3`). This yields protocol, carrier and codes in one go.
2. Open the soundbar and read the IR receiver's part number (carrier-frequency variants exist: 36/38/40 kHz).
3. Try a universal-remote code library entry for the soundbar's OEM/chipset.
