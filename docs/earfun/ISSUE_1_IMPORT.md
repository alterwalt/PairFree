# Squiglink empty-slot import — issue #1

## Reproduction and root cause

[Issue #1](https://github.com/alterwalt/PairFree/issues/1) was reproduced on a Pixel
9a running GrapheneOS with PairFree Dev and TW700 firmware 1.3.7 on 2026-11-30.
The original `Earfun Air Pro 4+ ANC 6K.txt` was retrieved from the phone’s Downloads.
The byte-identical regression fixture is
[`squiglink-6khz-regression.txt`](../../data/earfun/presets/squiglink-6khz-regression.txt):
492 bytes, CRLF, SHA-256
`de76e3c17bd00c2b292982759b26d63ae8dcfdc51be312ea246eb7264d243ca7`.

The file has nine configured peaking filters and a tenth **empty export slot**:

```text
Filter 10: OFF PK Fc 0 Hz Gain 0.0 dB Q 0.000
```

The Android file picker returned the document successfully. `ParametricTxt.parse`
previously created ten filters, including this placeholder. `EarfunPeq.validate`
then rejected its 0 Hz frequency before `ParametricEditorViewModel.importDocument`
could persist a preset or replace the draft. The error was handled, not a crash.
Sanitized PairFreePeq log excerpt:

```text
TXT import failed
java.lang.IllegalArgumentException: Filter 10 frequency (Hz) must be between 20.0 and 20000.0
    at EarfunPeq.validate$check(EarfunPeq.kt:22)
    at EarfunPeq.validate(EarfunPeq.kt:26)
    at ParametricEditorViewModel$importDocument$1.invokeSuspend(ParametricEditorViewModel.kt:126)
```

Filter counts from one through ten were already supported by the parser,
validator, persistence, draft and serializer. The failure was the importer's
interpretation of the empty marker, not a nine-filter limitation.

## Fix and invariants

The parser omits only an explicitly OFF peaking filter (`PK` or its `PEQ` alias)
whose frequency, gain and explicit Q are all literal numeric zero. Literal matching
prevents nonzero numbers that underflow a Double from being mistaken for markers.
Other disabled filters retain their parameters and positions. Enabled zero-value
filters, partial zero markers, invalid shelf filters and malformed instructions
still fail normal validation. A file containing only empty markers is rejected.

The nine configured filters retain their exact frequency, gain, Q, type, order and
−3.5 dB preamp. No dummy filter is stored or shown. Hardware limits, Bluetooth
transport, command queue and serializer are unchanged. The existing serializer
always writes ten frames: unused slots become 100 Hz, zero-gain, Q 1 peaking
filters with the preset's preamp. Applying the actual nine-filter preset writes
this neutral slot `0xAA`, clearing any previous tenth filter:

```text
FF 04 00 0A 00 1D 0E 01 AA FF 2E 01 2C 00 00 10 00 0D
```

Import only adds a local preset; application remains an explicit user action.

## Verification

- The new protocol regressions failed before the fix (11 failures among 12 tests).
- Complete suite after the fix: 181 Python, 961 protocol and 44 app tests passed.
  The 23 new regressions also passed against an isolated copy of the staged fix
  on the original PEQ commit, without the uncommitted UI redesign.
- Tests cover every configured count 1–10, bare and placeholder-padded TXT,
  configured disabled filters, duplicate frequencies, exact parameters, local
  storage, editor restoration/editing, preset selection, ten-frame serialization
  and neutral padding. A separate application-path test applies ten filters then the actual
  nine-filter fixture and checks that slot `0xAA` is explicitly cleared.
- Development APK built and installed with application data preserved. The merged
  dev and release manifests contain no INTERNET permission; no dependencies or
  permissions were added.
- The original 6 kHz export imported through the Pixel's document picker as nine
  filters. Reading local storage confirmed every parameter and preamp unchanged.
  Existing presets, graphic profiles and last-applied settings were preserved.

- Additional Pixel file-picker tests passed for every count 1–10, with blank export
  markers filling unused slots. Each preset retained its exact values and count
  in local storage and exposed exactly that many editor selectors. Selecting the
  last filter, editing the preamp and discarding the draft preserved the saved
  preset. Temporary test presets were deleted; existing profiles were preserved.
- A negative picker test with the tenth zero-frequency filter changed to ON
  correctly displayed the frequency-range error without changing persisted state.
- No EQ frames were transmitted during any import or local editing test.

## Owner-controlled hardware application

The owner manually applied the existing ten-filter preset, then the imported
6 kHz preset, and confirmed the requested comparison and expected sound. PairFree
Dev tracing captured exactly ten EQ-write frames for each operation, slots
`0xA1` through `0xAA`, with 20 successful socket writes and no write failures.
Each batch matched independently encoded expectations from its saved preset.
The previous tenth filter was 15,000 Hz, −11.8 dB, Q 0.5; the new tenth slot
was explicitly written as 100 Hz, 0 dB, Q 1.

All frames below have the GAIA header `FF 04 00 0A 00 1D 0E 01` (vendor
`0x001D`, command `0x0E01`). These are the observed payloads for the nine-filter
preset; every payload equals its expected bytes. All types are peaking (`0D`)
and each carries preamp −3.5 dB (`FF 2E`). Q reflects the existing 1/4096 wire
resolution; original values remain unchanged in local storage.

| Slot | Original Hz / dB / Q | Observed payload, equal to expected |
|---|---|---|
| `A1` | 30 / 0.4 / 1.9 | `A1 FF 2E 00 5A 00 18 1E 66 0D` |
| `A2` | 68 / -1.3 / 1.2 | `A2 FF 2E 00 CC FF B2 13 33 0D` |
| `A3` | 180 / 0.9 / 1.8 | `A3 FF 2E 02 1C 00 36 1C CD 0D` |
| `A4` | 250 / -3.1 / 0.5 | `A4 FF 2E 02 EE FF 46 08 00 0D` |
| `A5` | 450 / -0.8 / 1.2 | `A5 FF 2E 05 46 FF D0 13 33 0D` |
| `A6` | 770 / 1.5 / 2 | `A6 FF 2E 09 06 00 5A 20 00 0D` |
| `A7` | 1200 / 3.5 / 0.7 | `A7 FF 2E 0E 10 00 D2 0B 33 0D` |
| `A8` | 4400 / 5.1 / 1.9 | `A8 FF 2E 33 90 01 32 1E 66 0D` |
| `A9` | 6000 / -2.4 / 0.6 | `A9 FF 2E 46 50 FF 70 09 9A 0D` |
| `AA` | 100 / 0 / 1 (wire padding only) | `AA FF 2E 01 2C 00 00 10 00 0D` |

Application-level transmission intervals were 55.660–67.382 ms for the ten-filter
preset and 58.854–62.291 ms for the nine-filter preset, consistent with the existing
command pacing. No transport or pacing changes were needed.

Each batch received ten `FF 04 00 01 00 1D 0F 81 01` responses. Their meaning
remains unexplained: **`0F81 01` is not classified as a successful DSP
acknowledgement**. No `0E81` response appeared in the captured comparison.

This verifies parsing, stored values, serialization, application-level socket
transmission and the owner's listening result separately. There was no new HCI
capture, DSP state readback or acoustic measurement in this test. The neutral
`0xAA` write is verified byte-for-byte; the DSP state is not independently read
back. Raw logs and UI captures remain outside Git, and this report contains no
personal device identifiers.
