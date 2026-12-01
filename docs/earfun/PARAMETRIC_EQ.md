# TW700 native parametric EQ

The [upstream v0.22.0 integration report](UPSTREAM_INTEGRATION.md) covers coexistence
with upstream's adjustable-band EQ, profile compatibility and verification.

On an EarFun Air Pro 4+ (TW700), open Sound → PEQ. The preset library is the first
screen. Its header, response preview, last-applied indicator and actions stay fixed;
only the preset list scrolls. GEQ/PEQ changes the view without applying anything.
Tapping a saved preset applies it in one step. The graph can show a locally selected
or imported preset; “Last applied by this device” separately records what this
installation last queued, not a readback from the earbuds. Its info button explains
local actions, device precision and the limits of that status.
The applied preset's accent outline, fill and accessibility selection remain on
that preset when another preset is long-pressed. The menu target and graph preview
do not change which preset is marked as applied.

Import adds a local AutoEQ, Squiglink or Equalizer APO TXT preset without applying it.
Export writes compatible APO TXT with original numerical values and OFF filters.
Long-press a preset for Edit, Rename, Device precision, and Delete (last). Device
precision is optional, read-only information. Rename changes only the name; Delete
asks for confirmation without changing the earbuds' EQ. A name collision cannot
overwrite another saved preset.

New and Edit open a separate editor. All ten filter selectors stay visible in two
rows while the rest of the editor scrolls, including Save and Cancel at the bottom.
Long-press a selector to enable or disable that filter. Enabled filters use the
accent color; disabled filters are gray, with a filled highlight for the selected
filter in either state. Add, Remove and the EQ-wide preamp value share the first
scrolling row as equal-width buttons at normal height. The value button opens a
popup titled Preamp with a slider, precise numerical field and sign control.

Save always opens a naming dialog: blank for New, prefilled for Edit. It validates
and stores the draft locally without applying it. Cancel or switching to GEQ asks
before discarding changed drafts. Leaving Sound or temporarily losing the control
connection keeps the editor draft for return, including unfinished numerical text.
Applying accepts the existing serializer's nearest supported wire values without
a confirmation prompt. Stored and exported original values are never rewritten.

Each filter has its own type, frequency, gain, Q and enabled state. The preamp is
independent of filter gain. Original values are stored as doubles, including values
that need quantization on the wire. There is no fixed-band conversion, automatic
preamp calculation, silent clamping, or filter truncation.

Graphic EQ, its preset files and its profiles remain available. Selecting a graphic
profile or New replaces all ten slots and restores the graphic writer's existing
preamp behavior. Opening either editor does not send an EQ. Home shows the native
preset's name without drawing the unrelated graphic curve. The graphic hearing
finder and hearing-test entry points are hidden while native EQ is active.

## Preset navigation verification (2026-11-29–30)

The UI branch is based on `feature/earfun-parametric-eq` at `08bd55db`. This UI change
does not alter the Bluetooth transport, command queue, TXT parser or hardware
serializer. The separate import fix is recorded below.

- Complete checks on November 30: 181 Python tests, 961 protocol tests and 44 app
  tests passed; `./gradlew test :app:assembleDev :app:processReleaseMainManifest`
  succeeded. These totals include the separate import regressions. The merged
  release manifest has no INTERNET permission. No permissions or dependencies
  were added.
- New tests cover lossless APO export, rename and collision handling, persistent
  one-tap application without prior approval, blank/new and prefilled/edit naming,
  filter toggling with duplicate frequencies and unfinished values, draft restoration,
  and local operations preserving last-applied state without scheduling writes.
- On the Pixel 9a, an isolated review host with in-memory presets and no Bluetooth
  transport exercised Studio, Studio Light, Material You and Sketchbook. Library
  layouts were checked at 390 × 780 and 320 × 480 dp; additional checks covered
  640 × 360 dp, 1.3× text, an empty library and the ten-filter editor. Accessibility
  bounds confirmed that scrolling the list leaves the header, graph,
  applied-state indicator, action buttons and bottom navigation stationary.
- Simulated application checks covered GEQ/PEQ switching without writes, Save versus
  applying, optional precision information, naming, discard confirmation and deleting
  the applied preset without changing its snapshot. Editor checks cover fixed filter
  selectors, scrolling Save/Cancel, long-press enable/disable and the preamp popup.
- Picker checks during this redesign imported the ten-filter CRLF Squiglink
  regression file and returned to the PEQ library without applying it.
  Export preserved every original numerical value. A malformed TXT displayed its
  line-specific error. An unfinished signed entry produced immediate validation
  feedback and survived confirmed background process death with all ten filters.
  Rename, discard and deletion of the temporary preset also passed. The original
  PEQ library, graphic profiles and last-applied settings matched the before/after
  preference snapshots. No EQ write attempts or app runtime exceptions were observed
  in application tracing during these real-app checks.
- After the control refinements, the final installed APK restored both an entered
  naming-dialog value and an unfinished `-.` preamp-popup value across separately
  confirmed background process deaths. Cancelling both preserved the original PEQ
  library, graphic profiles and last-applied settings. Live tracing recorded no EQ
  writes or runtime exceptions during those checks.
- The applied-preset highlighting correction was built, installed and checked on
  the Pixel on November 30. Long-pressing each of two non-applied presets opened
  the correct menu; after dismissal the applied 6 kHz preset retained its accent
  outline and accessibility selection. Saved PEQ presets, graphic profiles and
  the last-applied EQ remained unchanged.

The review host and raw evidence stay outside the repository; the installed dev APK
contains no review activity. These checks verify navigation and local state, not a
new acoustic or DSP measurement. Applying EQ on hardware remains under the owner's
control. The nine-filter 6 kHz import investigation and fix remain separate in
commit `2cf732e8`; see [issue #1 verification](ISSUE_1_IMPORT.md). Its parser change
and fixture are not part of the UI commit.

## TXT subset

UTF-8 TXT (optional BOM), CRLF or LF, case-insensitive keywords, decimal/exponent
numbers, blank lines and `#` comments are accepted. Files are limited to 65,536
characters and read using Android's document picker; no broad storage permission,
network access or new dependency is required.

```text
Preamp: -6.25 dB
Filter 1: ON PK Fc 105.25 Hz Gain -2.15 dB Q 0.707
Filter 2: ON LSC Fc 90 Hz Gain 4.5 dB Q 0.71
Filter 3: OFF HSC Fc 8000 Hz Gain -1.75 dB Q 1.2
```

- `PK` / `PEQ`: peaking, with explicit Q.
- `LS` / `LSC`: low shelf; `HS` / `HSC`: high shelf. Explicit Q is preserved.
  When Q is omitted, resolve Equalizer APO's default slope S = 0.9 to
  `Q = 1 / sqrt((A + 1/A) * (1/S - 1) + 2)`, where `A = 10^(gain/40)`.
  This also matches the reference importer's handling of bare LS/HS. The editor
  shows the resolved Q, and EQ information explains the default.
- `OFF` filters retain all parameters and occupy one slot, but send a neutral
  peaking filter. Unused slots are also neutral, preventing leftover active filters.
- Squiglink's empty export marker `OFF PK Fc 0 Hz Gain 0.0 dB Q 0.000`
  (also `PEQ`) is omitted before validation. Other disabled filters remain intact;
  no enabled or other invalid filter is omitted. See the
  [issue #1 verification](ISSUE_1_IMPORT.md).
- Filter numbers are optional labels, as in APO; source order determines slot order.
  More than ten filters, including disabled filters, is an error.
- Missing preamp means 0 dB. Multiple preamp directives are rejected rather than
  summing an arbitrary APO processing chain.
- Common REW header lines are accepted. Unknown lines, unsupported filters,
  slope/corner-frequency variants (`LS 6dB`, `LSC 6 dB`), bandwidth forms, includes,
  channel routing, expressions, convolution and graphic EQ directives are rejected
  with a line number. Export a simple parametric preset with Q for these cases.

APO syntax is described in its [configuration reference](https://sourceforge.net/p/equalizerapo/wiki/Configuration%20reference/).
The shelf default comes from `BiQuadFilterFactory` in the
[APO source](https://sourceforge.net/p/equalizerapo/code/ci/main/tree/filters/BiQuadFilterFactory.cpp)
(and the corresponding [source mirror](https://github.com/mirror/equalizerapo/blob/master/filters/BiQuadFilterFactory.cpp)).

## Validation and wire format

Conservative supported ranges follow the reference's manual controls, not an
exhaustive measurement of the firmware's limits:

| Parameter | Accepted range | Wire representation |
| --- | --- | --- |
| Frequency | 20–20000 Hz | unsigned 16-bit big-endian, Hz × 3 |
| Gain | −12 to +12 dB | signed 16-bit big-endian, dB × 60 |
| Q | 0.25–15 | unsigned 16-bit big-endian, Q × 4096 |
| Preamp | −15 to 0 dB | signed 16-bit big-endian, dB × 60 |
| Filters | 1–10 | ten slots always sent, A1 through AA |

NaN, infinity and all out-of-range values are errors, even for disabled filters.
The supported subset fits every wire integer without overflow. The native encoder
rounds to nearest (ties toward positive infinity, matching JavaScript Math.round)
when the caller accepts device precision. The UI supplies that acceptance on an
explicit preset tap; optional Device precision information lists the adjustments.
Frequencies remain independent: rounding to 1/3 Hz is unrelated to graphic bands.
The raw original parameters are never rewritten to quantized values.

```text
FF 04 00 0A 00 1D 0E 01
index | preamp ×60 (2) | frequency ×3 (2) | gain ×60 (2) | Q ×4096 (2) | type (1)
```

The trailing type is `0D` peaking, `0A` low shelf or `0B` high shelf. Neutral slots
use 100 Hz, 0 dB, Q 1 and type `0D`; preamp still applies to the complete chain.
The existing graphic writer is unchanged, including its historical truncation and
model-specific master gain rules.

The protocol constants are generated from `data/earfun/commands.json`.
`data/earfun/parametric_vectors.json` was generated by executing the unmodified
`addHeader` and `serializeEQ` functions in
[ledoge's peq.html](https://github.com/ledoge/peq_for_earfun_air_pro_4_plus/blob/master/peq.html),
Git blob `8d88bd42fa03672b3aad0066ac784c2bdbb5dd8f`. It covers all three types,
signed gains/preamp, fractional frequency/Q, padding and all ten indexes. The
reference removes disabled filters before padding; PairFree instead writes a neutral
filter at their original position so each configurable slot keeps its identity.

## Capability and storage

`EarfunSession` exposes native PEQ only when explicitly identified as TW700. Because
the current device table shares one row with TW700AI, a shared model row alone is
insufficient. The driver passes the original paired Bluetooth name to the capability
check: the canonical EarFun Air Pro 4+ name enables TW700, while Air Pro 4+AI, Air Pro 5,
Air Pro 4 and other models do not. This is the same name-based identification available
to the existing EarFun driver, not a newly discovered firmware model identifier.

The preset library uses a separate versioned `peq_presets_TW700` key in the existing
local `TextStore`. Names may contain 1–80 characters. Importing a name already present
adds a numeric suffix; editing replaces the original entry in place and rejects a
name that belongs to another preset. Corrupt
entries are skipped individually, and unknown storage versions load no presets.
The existing per-address EQ setting gains an optional `parametric` object for the
last explicitly applied native preset; old graphic settings need no migration.
Deleting a library entry does not change the EQ already applied to the earbuds.

EarFun still does not restore EQ automatically on connect. A reopened screen shows
what this phone last queued, not a device-confirmed readback. Native values cannot
be exported through the graphic JSON export path. No changes are made to widget
profile choices; those continue to list graphic presets.

## Validation performed

Baseline before source changes, 2026-11-28:

- JDK 25.0.5, Gradle wrapper 9.8.1. The machine initially lacked an Android SDK.
  SDK platform 37.0 and build tools were installed under `/tmp/pairfree-android-sdk`;
  AGP selected build-tools 36.0.0. Repository build settings were not changed.
- 181 Python tests, 931 protocol tests, 7 app tests passed.
- Unmodified `./gradlew :app:assembleDev` passed with the SDK configured.
- Initial sandbox attempts could not write the Gradle cache or use local test sockets.
  Reruns with access passed. `testDevUnitTest` does not exist in this build; app unit
  tests use `testDebugUnitTest`. Overlapping baseline protocol-test runs collided
  in Gradle's result files; the isolated rerun passed. Subsequent verification uses
  one Gradle invocation for all tests and the APK.

Run from the repository root, with the Android SDK available:

```sh
python -m unittest discover -s tools -v
cd android
./gradlew test :app:assembleDev :app:processReleaseMainManifest :app:generateReleaseBuildConfig
```

Final pre-commit verification: 949 protocol tests, 25 app tests and 181 Python tests
passed, with no skipped tests. The development APK built successfully. The generated
release manifest excludes `android.permission.INTERNET`, and release `BuildConfig.DEBUG`
is `false`, disabling raw Bluetooth tracing. No dependencies or permissions were added.
Raw captures, bug reports, build outputs and local SDK configuration remain outside Git;
the CRLF regression fixture is explicitly protected from Git newline conversion.

The new tests cover TXT parsing and unsupported input, default shelf semantics,
range/count/finite validation, exact reference packets and padding, local persistence,
corrupt data, explicit precision acceptance, graphic/native switching, cancellation
when changing devices and exclusion of non-TW700 models. Interactive Android
verification of the subsequent fixes is recorded in the Pixel follow-up below.

## Hardware verification and remaining limits

The [firmware 1.3.7 hardware report](HARDWARE_VERIFICATION_TW700.md) confirms exact
native and graphic packets, a reversible audible 1 kHz cut, the ten-filter Squiglink
preset, and perceived persistence across reconnect, power cycle and a change of host.
The unexplained `0F81 01` response is not a successful DSP acknowledgement. Application
write pacing exceeded 50 ms; independent HCI packets sometimes clustered more closely.

Remaining checks:

- TW700AI, renamed devices, other models and other firmware are unverified. Bluetooth
  names are not authenticated model identifiers; other variants remain excluded.
- Measure peaking and shelf responses, absolute preamp attenuation and Q accuracy,
  including behavior under different codecs, sample rates and noise-control modes.
- Verify disabled-filter acoustics and replacement of prior non-neutral shelves.
  Neutral padding is verified at the byte level, not through coefficient readback.
- Check long-term retention and interaction with EarFun's own app. The current
  persistence result is an owner listening check, not a nonvolatile-memory guarantee.

## Pixel 9a / GrapheneOS follow-up

The first owner hardware check confirmed that graphic EQ works. On the original
PEQ build, a TXT selection returned to Home without importing. ADB reproduced this
on the Pixel 9a (EarFun firmware 1.3.7): the process survived both sides of the picker,
the activity instance stayed alive, the crash buffer held no PairFree exception,
and process-exit history had no dev-app crash. Bluetooth closed when the picker
covered the activity, then reconnected when it returned.

The cause was lifecycle ownership, not CRLF parsing or duplicate frequencies.
`LifecycleStartEffect` releases the screen's connection on stop. The subsequent
Idle/Connecting state removes `ConnectedScreen`, destroying its tab state, the
native editor's remembered draft and its activity-result launcher. Returning from
the picker could therefore discard the result and recreate Home, resembling a
restart without a process crash.

The import and export picker launchers live unconditionally at the app root. An activity-scoped
`ParametricEditorViewModel` handles document reads and saves independently of the
Bluetooth session, using `SavedStateHandle` for the raw draft text, selection,
notices and pending URI. The editor baseline, library selection and pending export
text also survive recreation. A root `SaveableStateHolder` preserves connected-screen
navigation by device address through reconnection. Native/graphic mode and the
precision-review snapshot use saveable state. Imports do not invoke any transport
or apply action. Provider errors are reported and logged with tag `PairFreePeq`;
display-name metadata is optional, and oversized reads remain bounded.

The editor now uses themed sliders alongside exact numerical fields: linear gain
and preamp, logarithmic frequency and Q. Calculating a thumb position never writes
back to the draft; only a user slider gesture changes a value. Signed fields request
Android's decimal and signed number flags and provide a ± fallback. Frequency/Q
request unsigned decimals. Incomplete input (empty, sign, decimal point) remains
editable and survives saved-state serialization; it temporarily disables the
response preview until valid. Preset names retain the normal text keyboard.

The combined graph sums enabled RBJ biquad responses and preamp on a logarithmic
20 Hz–20 kHz axis. The selected filter has a separate trace, and duplicate center
frequencies contribute independently. This is a 48 kHz mathematical preview, not
a firmware measurement. Filter selection stays above the scrolling controls.
Technical details are expandable. New starts at 31.5 Hz; Add doubles the preceding
frequency up to 20 kHz and never changes existing filters.

`data/earfun/presets/squiglink-regression.txt` is the owner's exact ten-filter
preset, stored with CRLF endings, including both 1200 Hz filters. Regression tests
cover its complete parameter list and precision, malformed imports, ten-filter
limits, unfinished signed input/restoration, octave defaults, slider mappings,
and combined/selected/shelf response calculations.

The revised dev APK was installed on the Pixel using `adb install -r` and launched
successfully. Existing EQ/profile preference values were compared before and after
and remained unchanged; neither installation was uninstalled and no application
data or security setting was cleared/changed. No EQ Apply action was performed.
The APK permissions are unchanged.

The initial post-install connection attempt timed out. A subsequent ADB test on
the same Pixel with the earbuds connected (firmware 1.3.7) passed:

- Selected `PairFree-Squiglink-regression.txt` from Downloads through the system
  document picker. The same process returned to the native editor with
  all ten filters and −3.6 dB preamp. Reading the local preset store confirmed
  every frequency, gain, Q, type and enabled state exactly matched the CRLF fixture.
- Selected filters 7 and 8 separately: both remained at 1200 Hz with their distinct
  gain/Q values. The horizontal selector exposed filter 10 at 15000 Hz, −11.8 dB,
  Q 0.5. The combined graph and selected-filter trace rendered correctly.
- Opened precision review, checked the five expected Q adjustments, then canceled.
  No adjustments were accepted and no EQ was applied.
- Inspected Android input attributes: gain used signed decimal `0x3002`, frequency
  used unsigned decimal `0x2002`. The installed keyboard showed a usable minus key.
  Entered `-`, then `-.`, then `-.4` through that keyboard; the editor retained
  intermediate text without resetting it or crashing.
- With the picker in front, used `am kill` on the background dev process. Selecting
  a malformed TXT restarted the process, restored the Sound/native tab,
  selected filter and unsaved `-.4` draft text, and displayed a useful line-3 import
  error. The existing draft and preset library survived. Logcat recorded the handled
  parser error under `PairFreePeq`, with no AndroidRuntime exception or new crash.
- New and Add initialized filters at 31.5, 63 and 126 Hz. Moving the frequency
  slider to its midpoint updated the numerical field to 632.5 Hz. Reloading the
  saved fixture restored its original values without applying it.
- Compared preferences before and after all interactions: only the imported
  parametric library and ordinary session history changed; applied EQ settings
  and existing graphic/profile values were unchanged. The editor was left showing
  the exact saved regression preset. No data was cleared or installation removed.

These checks validate import and editor behavior on this Pixel. A subsequent
owner-controlled hardware sequence verified native and graphic transmission,
neutral padding bytes, the audible peak-cut comparison and perceived persistence
after reconnect, power cycle and switching to the Linux host. See the
[TW700 hardware report](HARDWARE_VERIFICATION_TW700.md) for application and independent
HCI evidence, the unexplained `0F81 01` replies and the distinction between queue
pacing and HCI packet timing. Shelf behavior and quantitative filter/preamp response
remain unmeasured. The graph remains a mathematical preview, not an acoustic measurement.
