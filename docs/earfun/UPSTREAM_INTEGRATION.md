# Upstream integration — 2026-12-01

## Scope and history

The requested v0.20.0 integration target (`e420b727`) had been superseded by
upstream v0.22.0 when fetched. The owner approved integrating the latest upstream
tip, `f8b46440069ec1d4c96c29c2e665a6d09872b38b`, instead. The requested local branch
name remains `integration/0.20.0-peq`; it contains v0.22.0 despite that name.

The integration starts at the tested UI commit
`821f6479011eda2140bd41b5d76139032048cf19`. Both original feature branches retain
their tips and history. Local `main` was fast-forwarded to the approved upstream
tip; `origin/main` was at `e420b727` and was not pushed. The separate empty-slot
import fix remains commit `2cf732e8`, with its evidence in
[ISSUE_1_IMPORT.md](ISSUE_1_IMPORT.md). No history was rewritten.

## Conflict resolutions

Six files required explicit conflict resolution:

| File | Resolution |
|---|---|
| `Equalizer.kt` | Keep upstream's optional `tune` and native `parametric` as independent fields. Load and save both, defaulting absent fields to null. Keep upstream profile matching sensitive to tuning, while native EQ suppresses graphic-profile selection and uses its own encoder. |
| `SoundScreen.kt` | Retain the shared Sound header, mode switch and native editor; include upstream's frequency/Q panel inside the existing graphic-editing guard. |
| `PairFreeApp.kt` | Retain activity-scoped PEQ import/export launchers and saved connected-screen state. Also retain upstream's root-level local sleep-file selection and pass it to `ConnectedScreen`. |
| `strings.xml` | Retain both the PEQ strings and all new upstream device strings. |
| `README.md` | Keep upstream's additional brands and the native PEQ description; regenerate device totals from the combined model data. |
| `docs/devices/earfun.md` | Describe upstream adjustable bands and the separate TW700 native workflow, retaining their distinct verification status. |

The automatically merged `BandEqTarget`, `EarfunSession`, EQ opener, vendor
adapters and generated-table setup were reviewed as well. Upstream band tuning
reaches the existing graphic writer. Native PEQ continues through
`EarfunParametricTarget` and `EarfunPeq`; its parser, response model, serializer,
reference vectors and empty-slot fixture are unchanged from the tested UI branch.

## Separate EQ behavior and storage

- Upstream band EQ keeps its ordered integer frequencies, neighbouring-frequency
  bounds and device-specific Q steps, including its JSON profile import/export.
- Native TW700 PEQ retains arbitrary order and duplicate fractional frequencies,
  exact stored gain/Q/preamp, independent peaking/shelf types, and one to ten
  configured filters. Only the unchanged native serializer quantizes wire values
  and pads unused slots; every application still writes all ten slots.
- Existing graphic profiles lacking `hz`/`q` fields load with default bands.
  Existing native settings lacking band-tuning fields retain their `parametric`
  object. The versioned PEQ library key and format are unchanged.
- The native preset library, editor, fixed graph/actions, scrolling preset list,
  local file operations and applied-preset highlight are retained.

**Naming:** GEQ remains the label for the existing band equalizer view, even when
upstream permits moving its frequencies and Q. It is therefore no longer strictly
a fixed-frequency graphic EQ. PEQ identifies the separate TW700 workflow with
filter types, an explicit preamp and APO TXT presets. The labels are retained to
preserve the tested navigation; a future naming change would need a separate UI
decision.

## Android permission audit

Upstream adds `FOREGROUND_SERVICE_MEDIA_PLAYBACK` and `WAKE_LOCK` for user-started
local sleep audio. `LocalSleepPlayback` is non-exported, has foreground-service type
`mediaPlayback`, accepts a selected `content:` URI, and releases its media player,
audio focus and pending timeout on stop/destruction. It is not sticky and stops
when the audio route becomes noisy. These permissions belong to upstream sleep
playback, not PEQ. No permission or dependency was added by the conflict resolutions.

The merged development and release manifests exclude `INTERNET`. AndroidX's
generated signature-level `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` also appears
in the installed pre-integration app; it is not a new sleep-playback permission.

## Verification

- Python/data suite: 182 tests passed.
- Protocol suite: 1,036 tests passed, including all native PEQ reference vectors,
  count/padding cases, and upstream multi-brand band-tuning tests.
- Application suite: 54 tests passed. The three integration regressions cover
  legacy graphic storage, native snapshots from the tested UI branch, and
  GEQ → native PEQ → restart → tuned GEQ → Stock. Native order, duplicates,
  fractional values, shelf types and Q values outside the upstream tuning range
  remain intact, while the upstream GEQ constraints still apply.
- `:core:test` has no standalone test sources; the application tests exercise the
  shared core directly. All Android `test` tasks and `:app:assembleDev` passed.
- Desktop `:protocol:compileKotlinMingwX64`, `:core:compileKotlinMingwX64`,
  `:shell:compileKotlinMingwX64` and `:ui:compileKotlinMingwX64` all compiled
  successfully. Windows executables/tests cannot run on this Linux host; no
  desktop runtime verification is claimed.
- The development APK was installed with `adb install -r`, preserving app data.

- Preference snapshots before/after installation and navigation matched for all
  saved GEQ profiles, all three PEQ presets (10, 10 and 9 filters), and last-applied
  settings. No migration or data clearing was needed.
- On the Pixel 9a / GrapheneOS / TW700 firmware 1.3.7, the native library, the
  nine-filter editor, preamp popup and both mode switches passed visual/navigation
  checks. Long-pressing a different preset retained the applied highlight.
- The Android document pickers imported a disposable copy of the actual 6 kHz
  fixture and exported it from the library. The exported TXT contained exactly
  nine configured filters with every frequency, gain, Q, type and preamp preserved.
  Deleting only the disposable preset left the original profiles intact. No EQ
  writes or runtime crashes occurred during these local operations.
- The owner's first manual 6 kHz application transmitted ten frames matching the
  pre-integration expectations byte-for-byte, including neutral `0xAA`. All socket
  writes succeeded; intervals were 55.947–63.368 ms. The owner reported “looks good.”

The owner then exercised upstream GEQ and confirmed the controls and sound
responded. Tracing recorded a frequency change from 250 to 290 Hz, gain changes,
and Q 10 on slot `0xA8`. The Q-10 frame was:

```text
FF 04 00 0A 00 1D 0E 01 A8 FE 98 2E E0 FE 98 A0 00 0D
```

That decodes to slot `0xA8`, master gain −6 dB, 4,000 Hz, gain −6 dB and Q 10.
The owner finally applied the original ten-filter preset followed by the nine-filter
6 kHz preset and confirmed that the expected PEQ sound returned. Both complete
batches matched the original native encoding exactly. The final `0xAA` frame was
`FF 04 00 0A 00 1D 0E 01 AA FF 2E 01 2C 00 00 10 00 0D`, replacing the preceding
15 kHz / −11.8 dB tenth filter with a neutral slot. The two batches' intervals were
54.628–64.037 ms and 54.731–65.279 ms, respectively.

Across the entire manual comparison, tracing recorded 17 complete batches,
170 successful EQ-frame socket writes, no write failures and no runtime crashes.
The original saved GEQ/PEQ libraries remained unchanged, and the restored native
snapshot matched its pre-integration values exactly. Upstream band-tuning history
can coexist in the setting without influencing the native frames.

## Remaining limits

The GEQ-label ambiguity above remains. Windows runtime behavior and new upstream
features on other brands were not tested on physical hardware here; compilation
and their existing automated suites passed. Shelf acoustic verification remains
as documented in the original native PEQ report. The local sleep player's
permissions and lifecycle were reviewed, but playback was not started in this
session. `0F81 01` responses remain unexplained and are not classified as DSP
acknowledgements. There is no new HCI capture or EQ-state readback. Raw preference
snapshots, Logcat and screenshots remain outside Git. No audio playback or test EQ
is applied automatically.
