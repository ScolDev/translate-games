# Apply progress: obs-local-capture (batch 1)

Branch `feat/obs-local-capture`. Delivery: single PR with `size:exception` (about 1,600 production and 700 test lines). Not pushed, no PR.

## Status

23 of 25 tasks done (1.1-6.3). Pending: 7.1 (needs CI) and 7.2 (manual, on a device with OBS).

## Commits

| Commit | Content |
|---|---|
| 527e16c | feat(obs): add protocol core (phase 1) |
| dc2f102 | feat(obs): add capture policies (phase 2) |
| b15c022 | feat(obs): add OBS source settings (phase 3) |
| e90da19 | feat(obs): add websocket client and discovery (phase 4) |
| a5de4b5 | feat(obs): capture frames from the active scene (phase 5) |
| b4c9a7a | feat(ui): add OBS source card and connect screen (phase 6) |
| 10d025f | fix(obs): sample frames off the main thread (self-review) |

## How it was verified locally

No Android SDK is installed, so Gradle `testDebugUnitTest` and `assembleRelease` were NOT run.

- Unit and integration tests: kotlinc 2.4.0 + JUnit 4.13.2 with real OkHttp 4.12.0, MockWebServer 4.12.0, org.json 20240303 and coroutines 1.9.0; `R` and `StringRes` stubbed. Scope: `core/`, `data/AppSettings`, pure `obs/` files and `ObsClient`. Result: 149/149 (baseline before any edit: 82/82). `couchsubs/` and `remote/` tests were not run (untouched).
- Compile check: all `app/src/main` Kotlin compiled with the Compose compiler plugin against Robolectric `android-all` (API 35) and the AndroidX / ML Kit class jars, with a generated `R`. Passes. Two pre-existing `cameraManager` nullability errors come from the `android-all` annotations and were patched with `!!` in a scratch copy only.
- Not covered: aapt resource processing, manifest merge, R8 (release is minified), native build, Gradle dependency resolution.

## TDD cycle evidence

| Task | Test file | Layer | Safety net | RED | GREEN | Triangulate | Refactor |
|---|---|---|---|---|---|---|---|
| 1.1 | ObsAuthTest | Unit | N/A (new) | Unresolved `ObsAuth` | Passed | 2 cases, vector from openssl | None needed |
| 1.2 | ObsProtocolTest | Unit | N/A (new) | Unresolved `ObsProtocol` | Passed | 14 cases | None needed |
| 1.3 | ObsEndpointTest | Unit | N/A (new) | Unresolved `ObsEndpoint` | Passed | 7 cases | None needed |
| 1.4 | ObsDataUriTest | Unit | N/A (new) | Unresolved `ObsDataUri` | Passed | 3 cases | None needed |
| 1.5 | ObsSubnetTest | Unit | N/A (new) | Unresolved `ObsSubnet` | Passed | 2 cases | None needed |
| 2.1 | ObsTimingTest | Unit | N/A (new) | Unresolved `PollPacer`, `ReconnectBackoff`, `PollGate` | Passed | 4 cases | None needed |
| 2.2 | ObsConnectionPolicyTest | Unit | N/A (new) | Unresolved `ObsConnectionPolicy` | Passed | 6 cases | None needed |
| 2.3 | BlackFrameDetectorTest | Unit | N/A (new) | Unresolved `BlackFrameDetector` | Passed | 6 cases | None needed |
| 2.4 | ObsSecretFormatTest | Unit | N/A (new) | Unresolved `ObsSecretFormat` | Passed | 2 cases | None needed |
| 3.1 | AppSettingsTest | Unit | 82/82 | Unresolved `OBS`, `obsRoi`, `defaultFor`, `requiredReadsFor` | Passed | 5 new cases | Exhaustive `when` |
| 3.2 | none (adapter) | - | - | No test | Compile check only | - | - |
| 3.3 | RoiMappingTest (`pixelRect`); bitmap crop untested | Unit | 82/82 | Unresolved `pixelRect` | Passed | 3 cases | None needed |
| 4.1 | none (build config) | - | - | No test | Versions used by the harness | - | - |
| 4.2, 4.3 | ObsClientTest | Integration | N/A (new) | Unresolved `ObsClient`, `ObsConnectResult` | Passed | 13 cases | None needed |
| 4.4, 4.5 | none (adapters) | - | - | No test (the Hello probe is covered in ObsClientTest) | Compile check only | - | - |
| 5.1-5.3 | none (adapters) | - | 149/149 | No test | Compile check only | - | - |
| 6.1-6.3 | none (UI) | - | 149/149 | No test | Compile check; 30 OBS keys in each locale | - | - |

## Deviations and notes

- `ObsConnection.Reconnecting` carries no attempt number; the UI does not show one.
- `ObsClient.probe` (Hello check) lives in the client so it could be tested; `ObsDiscovery` uses it.
- The saved password is offered only to the host and port it was saved for. After a PC address change the app asks again.
- The scan uses port 4455 only, as the spec states; other ports need manual entry.
- design.md and the obs-connection spec now state the close code 4011 (no reconnect) rule.
- Context7 was not available in this session. OkHttp usage was checked by compiling and testing against the 4.12.0 jar.
- The manifest already allows cleartext traffic, so `ws://` needs no change.

## Risks for verify

- Black frame check: a frame with at least 98% dark samples skips OCR. White subtitles on a fully black cutscene can fall under that and never be read. This follows the design; check it in 7.2.
- R8 release build with OkHttp is unverified until CI.
- `main` does not contain commit cd5c191 (tts-reading-controls docs), so a PR from this branch includes it.

## Remaining

- [ ] 7.1 CI `testDebugUnitTest assembleRelease` (PR or manual dispatch).
- [ ] 7.2 Manual checklist on a device with the CI APK.
