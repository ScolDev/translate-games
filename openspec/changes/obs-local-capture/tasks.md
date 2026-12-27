# Tasks: OBS Local Capture

## Review Workload Forecast

| Field | Value |
|-------|-------|
| Estimated changed lines | ~2,000 (~1,300 production, ~700 test) |
| Delivery strategy | exception-ok (single PR) |
| Suggested split | Single PR, one commit per phase |

Decision needed before apply: No
Chained PRs recommended: No
Chain strategy: size-exception
400-line budget risk: High

## Rules
- Paths are relative to `app/src/{main,test}/java/com/ozkan/altyazi/`.
- RED: write the test, see it fail. GREEN: implement, then REFACTOR with tests green.
- Adapter and UI tasks (3.2, 4.4, 4.5, 5.x, 6.x, the bitmap crop in 3.3) have no unit tests; keep decisions in pure units and verify them in 7.2.
- Run `./gradlew testDebugUnitTest --no-daemon`. No local Android SDK: use a kotlinc + JUnit harness; CI is authoritative.

## Corrections (override design/spec)
- C1: read `sceneName`, fall back to `currentProgramSceneName`; the event carries `sceneName`.
- C2: close 4009 asks for the password; 4010 unsupported version; 4011 (kicked) MUST NOT reconnect (exception to the spec reconnect rule).
- C3: decoder accepts prefixed and raw base64.

## Phase 1: Protocol (`feat(obs): add protocol core`)
- [x] 1.1 RED/GREEN `obs/ObsAuth.kt`: externally computed vector (Handshake).
- [x] 1.2 RED/GREEN `obs/ObsProtocol.kt`: Identify (`eventSubscriptions=4`), request JSON; parse Hello, Identified, Event, Response (success 100, failure, missing fields); C1 (Active program scene).
- [x] 1.3 RED/GREEN `obs/ObsEndpoint.kt`: `ip:port`, default 4455, reject empty/malformed/70000, no secrets in `toString` (Manual entry).
- [x] 1.4 RED/GREEN `obs/ObsDataUri.kt`: C3, invalid gives null (Bad frame).
- [x] 1.5 RED/GREEN `obs/ObsSubnet.kt`: /24 without network, broadcast, own address (Discovery).

## Phase 2: Policies (`feat(obs): add capture policies`)
- [x] 2.1 RED/GREEN `obs/ObsTiming.kt`: `PollPacer` (280 ms minimum), `ReconnectBackoff` (1,2,4,8,15 s), poll gate (OBS, not paused, foreground) (Pacing, Suspension).
- [x] 2.2 RED/GREEN `obs/ObsConnectionPolicy.kt`: C2, drop after Identified reconnects; scan result: 1 connects, several list, 0 NotFound (Connection states, Discovery).
- [x] 2.3 RED/GREEN `obs/BlackFrameDetector.kt`: threshold, 3-frame hint, clears on picture (Black frame).
- [x] 2.4 RED/GREEN `obs/ObsSecretFormat.kt`: `v1:iv:ct` round-trip, garbage (Password protection).

## Phase 3: Settings (`feat(obs): add OBS source settings`)
- [x] 3.1 RED/GREEN `data/AppSettings.kt`: `FrameSource.OBS`, `obsRoi`, `roiFor`/`withRoi`, `Roi.defaultFor`, `requiredReadsFor` (max 2) (Separate OBS region, Required-reads cap). Add a placeholder `OBS` branch in `ui/MainScreen.kt` so `when` compiles.
- [x] 3.2 `data/SettingsRepository.kt`: `obs_roi_*` keys with default fallback (Restart).
- [x] 3.3 RED/GREEN pure `pixelRect` in `core/RoiMapping.kt`; add `crop(Bitmap, Roi)` in `camera/FrameCropper.kt`, never returning the input (Preview and crop).

## Phase 4: Adapters (`feat(obs): add websocket client and discovery`)
- [x] 4.1 `app/build.gradle.kts`: `okhttp:4.12.0`, test `mockwebserver:4.12.0`.
- [x] 4.2 RED `obs/ObsClientTest.kt` (MockWebServer): handshake with/without auth, 4009, request correlation, timeout, events.
- [x] 4.3 GREEN `obs/ObsClient.kt`: subprotocol `obswebsocket.json`, pure JVM, no password logging.
- [x] 4.4 `obs/ObsStore.kt`, `obs/ObsPasswordCipher.kt`: DataStore `"obs"`, Keystore AES-GCM; decrypt failure clears and re-asks (Key lost).
- [x] 4.5 `obs/ObsDiscovery.kt`: last host, then /24 TCP scan (48 concurrent, 400 ms), Hello confirmation (Unrelated service).

## Phase 5: Controller (`feat(obs): capture frames from the active scene`)
- [x] 5.1 `obs/ObsController.kt`: states, discovery, connect, save only after Identified, cancel/close (User leaves).
- [x] 5.2 Same file: scene follow, one-in-flight poll (`jpg`, width 1280, quality 80, 3 s timeout), preview, black-frame skip, reconnect.
- [x] 5.3 `ui/MainViewModel.kt`: `onObsFrame` with source guard into `analyzeCrop`, `setForeground`, reads cap, `resetRoi`, reset stabilizer on `obsRoi` change, `onCleared`; `MainActivity.kt` `onStart`/`onStop`.

## Phase 6: UI (`feat(ui): add OBS source card and connect screen`)
- [x] 6.1 `res/values/strings.xml`, `res/values-tr/strings.xml`: all OBS keys, including firewall hint and kicked message (Localization).
- [x] 6.2 `ui/obs/ObsScreen.kt`: scan states/results, always-available manual entry, password dialog, errors.
- [x] 6.3 `ui/SourcePicker.kt` third card, no camera permission; `ui/MainScreen.kt`, `ui/TopBar.kt`: routing, `PictureKind`, OBS preview/region/chip/hint, black-frame message (Routing).

## Phase 7: Verification
- [ ] 7.1 Full tests pass; both locales have equal OBS keys; CI `testDebugUnitTest assembleRelease` passes (needs a PR or manual dispatch).
- [ ] 7.2 Manual CI APK: scan, manual, password, scene switch, OBS restart, kick, pause/background, black frame, region persists/reset, small screen, Camera/Remote Play unchanged.
