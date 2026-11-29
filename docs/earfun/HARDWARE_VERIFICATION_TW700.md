# TW700 hardware verification — firmware 1.3.7

Status: the requested hardware sequence and a diagnostic capture repeat were completed on 2026-11-28. Serialization, application writes, independent HCI payloads and owner-reported acoustic/persistence results agree. Reply semantics and link-level timing remain qualified as described below.

Environment: Fedora Linux host; Pixel 9a / GrapheneOS; EarFun Air Pro 4+ (TW700), firmware 1.3.7; PairFree Dev.

## Evidence levels

| Level | Status |
| --- | --- |
| Serialization | All 30 frames for both diagnostics and the supplied Squiglink TXT match the independently executed reference serializer; protocol tests pass. |
| Socket transmission of test EQ | 160 EQ frames in 16 complete ten-slot applications; every write/flush returned successfully. No write failure or AndroidRuntime exception was observed. |
| Independent HCI transmission | 70 unique EQ TX frames and 70 correlated RX responses across two captures. Flat, cut, Stock and Squiglink patterns all independently verified; earlier applications had rotated out. |
| Device acknowledgement of test EQ | All 160 app-observed replies use `0F81 01`, independently confirmed for 70 in HCI. This has GAIA v3 error form, yet accompanies working PEQ and graphic EQ. No success-form acknowledgement or coefficient readback established. |
| Acoustic response | Owner reports a definite vocal cut with diagnostic PEQ and normal/earlier flat vocals after reapplying flat. Qualitative A/B/A confirmation; not a measured response. |
| Persistence after reconnect/power cycle/host change | Owner confirmed retained Squiglink sound after each of the three transitions, without reapplying EQ before the listening check. |

## Capture preparation

The original debug logger exposes received chunks, but outgoing GAIA frames are summarized without their complete headers and write failures can be swallowed by the conversation sender. Its generic SOUNDPEATS command-name annotations can also mislabel EarFun command IDs. Analysis uses raw bytes and EarFun's command table instead.

Development-only `SppTrace` instrumentation is gated by `BuildConfig.DEBUG` and the existing debug logging callback. It records link/write IDs, monotonic timestamps, complete hexadecimal TX attempts, TX_OK after write/flush returns, TX_FAILED on exception, raw RX chunks, and reassembled GAIA RX frames with vendor and command IDs. Raw headers are retained. Large records have byte offsets to avoid Logcat truncation. The existing transport, queue and 50 ms pacing remain in place. Instrumented APK SHA-256: `dc77ea42402ad55b8ae85376227ec8e5623b51b6559d907aadbf8b884254285f`. TX_OK means local socket write/flush returned, not DSP acceptance.

The instrumentation build passed 949 protocol, 25 app and 181 Python tests and `:app:assembleDev`, then was installed using `adb install -r`. The first Python run hit three sandbox local-socket permission errors; the same tests passed with local-socket access. No dependencies or permissions were added. Existing app data was retained. The agent has not applied any test EQ or changed Bluetooth/security settings.

Completed `PairFree:V` / `AndroidRuntime:E` monitoring was saved in the private directory `/tmp/pairfree-hardware-test` (mode 0700). Raw application logs, both bug reports and extracted HCI captures stay there, outside the repository. No raw capture is uploaded. The two diagnostic TXT files are in the phone's Downloads directory; importing them saves locally without applying.

At preparation time `persist.bluetooth.btsnooplogmode` and `persist.bluetooth.btsnoopdefaultmode` were empty. The owner confirmed full HCI logging enabled, Bluetooth restarted and the earbuds reconnected. Both ADB properties still returned empty, but the first bug report contained full HCI files. Empty properties therefore did not establish that logging was disabled. The repository `SnoopScanner` is available for ACL/L2CAP reassembly; its GAIA scanner does not reassemble GAIA across separate RFCOMM data frames, so any such fragmentation must be handled separately before claiming completeness. No Wireshark/tshark executable was found on the host. A private analysis helper added per-RFCOMM-stream GAIA reassembly, validated with synthetic splitting across both RFCOMM and ACL packets, and cross-checked its results against the repository scanner.

## Expected serialization

Independently executed the unmodified `addHeader` and `serializeEQ` functions from [the reference implementation](https://github.com/ledoge/peq_for_earfun_air_pro_4_plus/blob/master/peq.html). The locally saved, LF-normalized source has SHA-256 `4b5716a315e1e726cca4747fd3461eb80a462a0f500dba7fa25305b8a8b07d6f`. Both diagnostics use −6 dB preamp. Q 0.700 is represented by 2867/4096 = 0.699951171875, requiring the app's explicit precision acceptance.

Each expected native transmission contains exactly ten 18-byte frames, indices A1 through AA. The header is `FF 04 00 0A 00 1D 0E 01`. Frequency and Q are unsigned big-endian; gain and preamp are signed big-endian.

| Field | Diagnostic bytes | Decoded value |
| --- | --- | --- |
| Slot | A1 | 1 |
| Preamp | FE 98 | −360 / 60 = −6 dB |
| Frequency | 0B B8 | 3000 / 3 = 1000 Hz |
| Gain | FD 30 | −720 / 60 = −12 dB |
| Q | 0B 33 | 2867 / 4096 = 0.699951171875 |
| Type | 0D | Peaking |

### Flat reference

| Slot | Expected frame | Observed |
| --- | --- | --- |
| A1 | `FF 04 00 0A 00 1D 0E 01 A1 FE 98 0B B8 00 00 0B 33 0D` | Exact app + HCI match; TX_OK |
| A2 | `FF 04 00 0A 00 1D 0E 01 A2 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A3 | `FF 04 00 0A 00 1D 0E 01 A3 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A4 | `FF 04 00 0A 00 1D 0E 01 A4 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A5 | `FF 04 00 0A 00 1D 0E 01 A5 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A6 | `FF 04 00 0A 00 1D 0E 01 A6 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A7 | `FF 04 00 0A 00 1D 0E 01 A7 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A8 | `FF 04 00 0A 00 1D 0E 01 A8 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A9 | `FF 04 00 0A 00 1D 0E 01 A9 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| AA | `FF 04 00 0A 00 1D 0E 01 AA FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |

### Diagnostic midrange cut

| Slot | Expected frame | Observed |
| --- | --- | --- |
| A1 | `FF 04 00 0A 00 1D 0E 01 A1 FE 98 0B B8 FD 30 0B 33 0D` | Exact app + HCI match; TX_OK |
| A2 | `FF 04 00 0A 00 1D 0E 01 A2 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A3 | `FF 04 00 0A 00 1D 0E 01 A3 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A4 | `FF 04 00 0A 00 1D 0E 01 A4 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A5 | `FF 04 00 0A 00 1D 0E 01 A5 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A6 | `FF 04 00 0A 00 1D 0E 01 A6 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A7 | `FF 04 00 0A 00 1D 0E 01 A7 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A8 | `FF 04 00 0A 00 1D 0E 01 A8 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| A9 | `FF 04 00 0A 00 1D 0E 01 A9 FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |
| AA | `FF 04 00 0A 00 1D 0E 01 AA FE 98 01 2C 00 00 10 00 0D` | Exact app + HCI match; TX_OK |

### Squiglink

| Slot | Expected frame | Observed |
| --- | --- | --- |
| A1 | `FF 04 00 0A 00 1D 0E 01 A1 FF 28 00 54 00 18 14 CD 0D` | Exact app + HCI match; TX_OK |
| A2 | `FF 04 00 0A 00 1D 0E 01 A2 FF 28 00 CC FF B2 11 9A 0D` | Exact app + HCI match; TX_OK |
| A3 | `FF 04 00 0A 00 1D 0E 01 A3 FF 28 02 1C 00 36 1C CD 0D` | Exact app + HCI match; TX_OK |
| A4 | `FF 04 00 0A 00 1D 0E 01 A4 FF 28 02 EE FF 46 08 00 0D` | Exact app + HCI match; TX_OK |
| A5 | `FF 04 00 0A 00 1D 0E 01 A5 FF 28 05 28 FF D0 18 00 0D` | Exact app + HCI match; TX_OK |
| A6 | `FF 04 00 0A 00 1D 0E 01 A6 FF 28 09 60 00 60 20 00 0D` | Exact app + HCI match; TX_OK |
| A7 | `FF 04 00 0A 00 1D 0E 01 A7 FF 28 0E 10 00 D2 0B 33 0D` | Exact app + HCI match; TX_OK |
| A8 | `FF 04 00 0A 00 1D 0E 01 A8 FF 28 0E 10 FF D6 20 00 0D` | Exact app + HCI match; TX_OK |
| A9 | `FF 04 00 0A 00 1D 0E 01 A9 FF 28 35 E8 01 3E 1C CD 0D` | Exact app + HCI match; TX_OK |
| AA | `FF 04 00 0A 00 1D 0E 01 AA FF 28 AF C8 FD 3C 08 00 0D` | Exact app + HCI match; TX_OK |

For the diagnostic profiles, slots A2–AA are neutral peaking filters at 100 Hz, 0 dB gain and Q 1, retaining −6 dB preamp. For Squiglink, all ten source filters are active and retain their order, including the two distinct 1200 Hz filters. The stored TXT remains exact; only accepted wire Q values are rounded.

## Decoded Squiglink values

All ten observed application and HCI frames carry preamp −3.6 dB and peaking type `0D`.

| Slot | Frequency (Hz) | Gain (dB) | Source Q | Transmitted Q |
| --- | --- | --- | --- | --- |
| A1 | 28 | 0.4 | 1.3 | 1.300048828125 |
| A2 | 68 | -1.3 | 1.1 | 1.100097656250 |
| A3 | 180 | 0.9 | 1.8 | 1.800048828125 |
| A4 | 250 | -3.1 | 0.5 | 0.500000000000 |
| A5 | 440 | -0.8 | 1.5 | 1.500000000000 |
| A6 | 800 | 1.6 | 2 | 2.000000000000 |
| A7 | 1200 | 3.5 | 0.7 | 0.699951171875 |
| A8 | 1200 | -0.7 | 2 | 2.000000000000 |
| A9 | 4600 | 5.3 | 1.8 | 1.800048828125 |
| AA | 15000 | -11.8 | 0.5 | 0.500000000000 |

## Manual test record

| Step | Operation | Packet/response/timing result | Owner acoustic/persistence report |
| --- | --- | --- | --- |
| 1 | Apply flat reference | 22:10:13.289 phone time: ten matching frames, ten TX_OK, ten `0F81 01` replies; 53.216–58.291 ms from prior flush to next attempt | Owner confirmed application; the return to this sound was confirmed in step 3 |
| 2 | Apply diagnostic midrange cut | 22:12:15.764: ten matching frames, all TX_OK, ten `0F81 01` replies; 54.880–62.467 ms flush-to-attempt gaps | “definitley a cut to vocals.” |
| 3 | Reapply flat reference | 22:13:56.894: ten matching frames, all TX_OK, ten `0F81 01` replies; 55.517–61.262 ms flush-to-attempt gaps | “returns to the earlier flat vocals. normal.” |
| 4 | Restore stock graphic EQ | 22:14:39.716: ten frames match existing graphic Stock encoder. Owner also made two other graphic applications and two later Stock applications; all complete, TX_OK, with `0F81 01` replies | “yep flat but the graphic eq works.” |
| 5–6 | Import/apply actual Squiglink; compare all ten filters | 22:16:41.813: all ten exact reference matches, TX_OK; 51.790–64.582 ms flush-to-attempt gaps; ten `0F81 01` replies | “yep, now the expected eq is applied.” |
| 7 | Disconnect/reconnect earbuds | New control connection and ordinary setup/reads; no automatic EQ resend. A later manual comparison was recorded separately | Owner confirmed the Squiglink sound remained |
| 8 | Power-cycle earbuds | New setup/read traffic, no automatic EQ resend; later Stock → Squiglink comparison captured separately | Owner confirmed retained Squiglink sound |
| 9 | Connect earbuds to the Linux host | Phone capture cannot independently establish host playback behavior | Owner confirmed retained Squiglink sound on the Linux host without reapplication |

Each application was checked for ten ordered slots, write outcomes, complete bytes, timing and incoming responses. Intervening commands were checked against the existing initialization/read requests. No factory-reset, reboot, firmware-update or unrelated setting write was sent by PairFree during the recorded test.

## Complete application trace

Phone local clock (EST); monotonic timing measures the interval from the preceding socket flush returning to the next write attempt. No interval is a DSP acknowledgement.

| Time | Operation | Frames / write outcomes | Gap range (ms) | Replies |
| --- | --- | --- | --- | --- |
| 22:10:13.289 | flat | 10 / all TX_OK | 53.216–58.291 | 10 × `0F81 01` |
| 22:12:15.764 | cut | 10 / all TX_OK | 54.880–62.467 | 10 × `0F81 01` |
| 22:13:56.894 | flat | 10 / all TX_OK | 55.517–61.262 | 10 × `0F81 01` |
| 22:14:39.716 | stock_graphic | 10 / all TX_OK | 55.698–63.878 | 10 × `0F81 01` |
| 22:14:44.622 | Graphic band 7 at 1.0 dB | 10 / all TX_OK | 55.068–67.511 | 10 × `0F81 01` |
| 22:14:46.289 | Graphic band 7 at 6.0 dB | 10 / all TX_OK | 55.257–58.404 | 10 × `0F81 01` |
| 22:14:49.200 | stock_graphic | 10 / all TX_OK | 53.651–61.270 | 10 × `0F81 01` |
| 22:14:50.096 | stock_graphic | 10 / all TX_OK | 55.273–64.392 | 10 × `0F81 01` |
| 22:16:41.813 | squiglink | 10 / all TX_OK | 51.790–64.582 | 10 × `0F81 01` |
| 22:19:12.645 | stock_graphic | 10 / all TX_OK | 53.996–64.281 | 10 × `0F81 01` |
| 22:19:22.197 | squiglink | 10 / all TX_OK | 54.713–60.936 | 10 × `0F81 01` |
| 22:20:32.003 | stock_graphic | 10 / all TX_OK | 54.394–63.214 | 10 × `0F81 01` |
| 22:20:43.562 | squiglink | 10 / all TX_OK | 55.041–58.589 | 10 × `0F81 01` |
| 22:31:28.832 | flat (HCI repeat) | 10 / all TX_OK | 54.970–65.718 | 10 × `0F81 01` |
| 22:31:45.747 | cut (HCI repeat) | 10 / all TX_OK | 54.766–62.686 | 10 × `0F81 01` |
| 22:31:58.527 | flat (HCI repeat) | 10 / all TX_OK | 54.910–60.969 | 10 × `0F81 01` |

All 16 groups contain A1–AA exactly once, for 160 EQ frames. Every native group matches its reference serializer output byte-for-byte; the Stock groups match the unchanged graphic encoder. The two graphic gain adjustments preserve Stock frequencies/Q/types and change only band 7 gain (+1 then +6 dB). All EQ groups receive the same response form, including the graphic EQ the owner confirmed works. No success-form acknowledgement or DSP readback was observed.

The owner confirmed the additional Stock → Squiglink comparison after checking reconnect persistence was manual. Extra comparisons are recorded separately from retention checks. Across the recorded application session, every non-EQ TX frame matches `EarfunSession.start()` or `batteryRequests()`; no unrelated setting, reset, restart or firmware-update command was found. Power cycling and connection changes were performed by the owner.

## Independent HCI evidence

The first 43 MB bug report contained both `btsnoop_hci.log` (22,804,416 bytes) and its `.last` file (5,159,117 bytes). The current file had 64,079 records, zero truncated records, 15 ACL continuation packets, 648 valid RFCOMM data frames and no invalid RFCOMM header checksums. It yielded 545 GAIA frames; all 545 matched the repository `SnoopScanner` result. No GAIA frame spanned multiple RFCOMM data frames in this retained capture, and no partial GAIA stream remained.

The control channel was identified through successful L2CAP PSM 0x0003 negotiation, RFCOMM UIH frames with valid FCS, and GAIA vendor 001D/000A traffic. Its link was matched privately to the previously verified EarFun device address; no address is reproduced here. The first capture used control DLCI 24 (server channel 12); the repeated diagnostics used DLCIs 22 and 24 (channels 11 and 12). CIDs changed across reconnects. Channel numbers were discovered from each connection, not assumed constant. Audio channels and unrelated device traffic were excluded from this analysis.

Full HCI data is available on this GrapheneOS build, but rotation removed the original 22:10–22:16 applications before collection. The first capture independently preserves the four later Stock/Squiglink applications (22:19:12, 22:19:22, 22:20:32 and 22:20:43): all 40 TX frames exactly match the application trace and expected encoders, with 40 identical `FF 04 00 01 00 1D 0F 81 01` RX responses. The previous file contains no test EQ frames.

HCI TX spacing for those four groups was respectively 55.422–64.842, 23.937–111.977, 3.575–123.856 and 2.876–136.257 ms. HCI TX timestamps lagged corresponding app TX_BEGIN log timestamps by approximately 1.176–108.425 ms. This is consistent with buffering/scheduling below the app, but the capture alone does not isolate its cause. **The application respects the 50 ms queue gap; HCI timestamps do not establish a minimum 50 ms link-level gap.** HCI is a host/controller trace, not an over-the-air radio capture.

The owner authorized a short flat → cut → flat repeat to recover independent diagnostic coverage. It was recorded at 22:31:28.832, 22:31:45.747 and 22:31:58.527, all ten-slot exact application matches, all TX_OK, with ten `0F81 01` responses each. A second bug report was requested immediately, before any Bluetooth restart. Its current snoop file (15,268,613 bytes) contained 42,980 records, zero truncated records, two ACL continuations, 552 valid RFCOMM data frames and no invalid FCS. Both parsers agreed on all 528 GAIA frames. There were no fragmented or pending GAIA frames. All 30 repeated diagnostic TX frames match the expected/application bytes exactly, with 30 matching `0F81 01` replies. HCI TX spacing was 21.916–104.468 ms for flat, 55.013–69.832 ms for cut and 58.286–62.656 ms for the final flat application. Its `.last` file is byte-identical to the first capture’s current file and was not double-counted.

There are 70 unique HCI-verified EQ writes across seven applications: two Stock, two Squiglink, two flat and one cut. These cover every requested preset pattern, but do not retroactively supply HCI evidence for the 90 earlier app-observed writes lost to rotation. Raw HCI timestamps are UTC; the tables above use the phone’s EST clock.

## Remaining uncertainties and cleanup

The first native transmission matched the reference, but every slot received `FF 04 00 01 00 1D 0F 81 01`. Under the GAIA v3 packing already documented in `docs/jabra/PROTOCOL.md`, `(0x0F81 >> 7) & 3` is error type 3, for feature 7 / operation 1. This interpretation is also consistent with the [independent Sennheiser protocol implementation](https://github.com/xndbogdan/sennheiser-control/blob/main/PROTOCOL.md). The exact TW700 meaning of error byte `01` remains unverified; do not invent a success/error name from another protocol. This is a protocol discrepancy requiring investigation, not evidence of acoustic application. The owner nevertheless heard the diagnostic vocal cut and its reversal. Therefore these responses cannot, by themselves, be treated as proof that no EQ was applied. The owner also confirmed retained sound after reconnect, power cycle and switching to the Linux host. These are qualitative listening results, not measured transfer functions or coefficient readback. The session does not wait for an EQ acknowledgement or read back DSP coefficients. Correlated reply packets must be interpreted from their contents; a generic success status would still not prove an acoustic change. The graph is a mathematical preview, not a hardware measurement.

No calibrated frequency-response, absolute preamp attenuation, individual filter-Q accuracy, low/high-shelf behavior, disabled-slot behavior, alternate codec/sample-rate/noise-mode behavior or long-term nonvolatile retention was measured in this sequence. Padding and all ten writes are verified at the byte level; the listening evidence confirms the requested peak-cut comparison and perceived persistence. Neither the phone trace nor HCI log is DSP coefficient readback.

Both bug reports and all raw Bluetooth data remain under `/tmp/pairfree-hardware-test`, outside the repository, with the directory restricted to mode 0700. No raw data was uploaded. The USB disconnect occurred after both bug reports were saved and did not affect the verified test evidence; ADB connectivity was subsequently confirmed.

The owner was reminded to disable Bluetooth HCI snoop logging after the final capture. The last test left the flat reference applied; restoring Squiglink remains a manual owner action. Development-only transport tracing is retained for future diagnosis, with instantiation disabled in release builds. Raw traces can contain private payloads and must remain outside Git; only sanitized findings belong in reports.
