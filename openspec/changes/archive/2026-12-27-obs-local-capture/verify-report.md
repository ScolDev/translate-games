# Verify Report: obs-local-capture

**Verdict**: PASS WITH WARNINGS (0 CRITICAL, 2 WARNING, 6 SUGGESTION)

Mode: Strict TDD. Verified HEAD: `7d11ff3` (merged into `main` as `769bb08`, PR #2).

## Completeness

| Metric | Value |
|---|---|
| Tasks | 25/25 done (7.1 and 7.2 marked during verify) |
| Artifacts checked | proposal, 3 delta specs, design, tasks, apply-progress |

- 7.1: CI passed on HEAD, and `values` / `values-tr` hold the same 30 OBS keys (checked by diff).
- 7.2: based on the user's device test of the APK on 2026-12-27 ("everything works"). No per-item checklist result and no build number were recorded.

## Build and test evidence

| Check | Result |
|---|---|
| CI run 52073291543, head `7d11ff3`: `./gradlew testDebugUnitTest assembleRelease` | BUILD SUCCESSFUL (re-checked with `gh run view`) |
| CI run 52063420666, head `fe1ee48` | BUILD SUCCESSFUL |
| Local kotlinc + JUnit harness (`core/`, `AppSettings`, pure `obs/`, `ObsClient`) | 149/149 passed |
| Local compile of all `app/src/main` Kotlin (Compose plugin, scratch copy) | exit 0 |
| Coverage | Skipped: no coverage tool |
| Linter | Not available |

Gradle cannot run locally (no Android SDK). CI is authoritative.

## Spec compliance matrix

COMPLIANT: a passing test covers the outcome. PARTIAL: the decision logic is tested, the adapter or UI wiring is not. MANUAL: source inspection and the device test only.

| Spec / scenario | Covering evidence | Status |
|---|---|---|
| Selection: Select OBS | `SourcePicker`, `MainScreen` OBS branch has no permission gate | MANUAL |
| Selection: Leaving OBS | `selectSource` closes OBS; `onObsFrame` source guard | MANUAL |
| Selection: Independent edit | `AppSettingsTest` (changing the OBS region) | COMPLIANT |
| Selection: Restart | `obs_roi_*` keys in `SettingsRepository` | MANUAL |
| Selection: Reset | `AppSettingsTest` (default region per source); `resetRoi` | PARTIAL |
| Selection: First use | `AppSettingsTest` (`obsRoi` default) | COMPLIANT |
| Selection: Upgrade | `AppSettingsTest` (region per source); repository untested | PARTIAL |
| Connection: Last host reachable | `ObsClientTest` probe; `ObsController.search` | PARTIAL |
| Connection: Unrelated service | `ObsClientTest` (probe rejects silent socket and web server) | COMPLIANT |
| Connection: Nothing found | `ObsConnectionPolicyTest`; `ObsScreen` message and hint | PARTIAL |
| Connection: Invalid port | `ObsEndpointTest`; `ManualEntry` | PARTIAL |
| Connection: No authentication | `ObsClientTest` | COMPLIANT |
| Connection: Wrong or missing password | `ObsClientTest`, `ObsConnectionPolicyTest` | COMPLIANT |
| Connection: Stored password reused | `ObsSecretFormatTest`; `ObsStore`, `ObsPasswordCipher` | PARTIAL |
| Connection: Key lost | `ObsSecretFormatTest` (garbage); `ObsStore.load` drops the value | PARTIAL |
| Connection: OBS restarted | `ObsConnectionPolicyTest`, `ObsTimingTest`; `runSession` | PARTIAL |
| Connection: Kicked by OBS | `ObsConnectionPolicyTest`, `ObsClientTest` (4011) | COMPLIANT |
| Connection: User leaves | `disconnect` cancels the job | MANUAL |
| Connection: Both locales | Key diff of both resource files (static check) | COMPLIANT |
| Capture: Scene switch | `ObsClientTest` (events), `ObsProtocolTest`; `capture` | PARTIAL |
| Capture: Slow response | `ObsTimingTest`; sequential poll loop | PARTIAL |
| Capture: Bad frame | `ObsDataUriTest`, `ObsProtocolTest`; `handleFrame` | PARTIAL |
| Capture: Pause and resume | `ObsTimingTest` (`PollGate`); `updatePolling` | PARTIAL |
| Capture: Subtitle in region | `RoiMappingTest` (`pixelRect`); `onObsFrame` to `analyzeCrop` | PARTIAL |
| Capture: Region moved | `onObsFrame` reads current `obsRoi`; stabilizer reset | MANUAL |
| Capture: Best quality | `AppSettingsTest` (at most two reads) | COMPLIANT |
| Capture: Back to camera | `AppSettingsTest` (other sources keep reads) | COMPLIANT |
| Capture: Source inactive (black) | `BlackFrameDetectorTest`; hint overlay | PARTIAL |
| Capture: Subtitle over black cutscene | `handleFrame` always calls `frameSink` | MANUAL |
| Capture: Picture returns | `BlackFrameDetectorTest` (picture clears hint) | PARTIAL |

Totals: 9 COMPLIANT (one by static check), 15 PARTIAL, 6 MANUAL, 0 FAILING.

## Design coherence

| Decision | Followed |
|---|---|
| Pure `obs/` logic with thin adapters; `ObsClient` pure JVM | Yes |
| Separate `ObsStore`, Keystore AES-GCM password | Yes |
| Active program scene only, followed by events | Yes |
| One request in flight, 280 ms minimum, 3 s timeout | Yes |
| Poll gate: OBS, not paused, foreground; socket kept open | Yes |
| Backoff 1-15 s; no retry on auth failure or kick | Yes |
| Black frame shows a hint only (3 frames); OCR always runs | Yes |
| Reads capped at 2; `analyzeCrop` seam unchanged | Yes |
| Translator stays visible while reconnecting (spec, `7d11ff3`) | Yes |

## TDD compliance

| Check | Result | Details |
|---|---|---|
| Evidence reported | Pass | Table in `apply-progress.md` |
| Tasks have tests | Pass | All tasks with testable logic; adapter, UI and build tasks are exempt by the tasks rules |
| RED | Pass | All listed test files exist; the failing state itself cannot be re-checked (tests and code share commits) |
| GREEN | Pass | 149/149 locally and in CI |
| Triangulation | Pass | Reported case counts match the test files |
| Safety net | Pass | 82/82 baseline for modified files; other test files are new |

Test layers for this change: 54 unit, 13 integration (`ObsClientTest`, MockWebServer), 0 E2E.

Assertion quality: no tautologies, ghost loops or assertions without production calls found.

## Issues

### CRITICAL
None.

### WARNING
1. **21 of 30 scenarios are not fully covered by automated tests** (15 PARTIAL, 6 MANUAL). A strict reading of the verify rules would mark them UNTESTED (critical). They are rated as warnings because design and tasks define a manual layer for adapters and UI, and the user's device test passed. That test is a general confirmation, so edge cases such as key loss, kick, or a subtitle over a black cutscene are not individually evidenced.
2. **The two post-apply fixes have no regression test.** `fe1ee48` (OCR on black frames) and `7d11ff3` (translator kept while reconnecting) live in `ObsController` and `MainScreen`, which no test exercises.

### SUGGESTION
1. The black-frame message is shown twice in the split layout (overlay on the picture and footer text).
2. Stale notes: "Risks for verify" in `apply-progress.md` still says black frames skip OCR; the first item under design "Open Questions" is already resolved in the specs.
3. The obs-frame-capture spec implies the hint on any black frame; design and code wait for 3 consecutive ones. Align the wording.
4. Known limitation (pre-existing): the paused state carries over when switching source.
5. The proposal's "translated within about 1 s" criterion was not measured.
6. The `ObsClient` comment says the password is never "kept", but the session object holds it in a field.

## Next step
`sdd-archive`. The PR is already merged, so this report and the `tasks.md` update still need to be committed.
