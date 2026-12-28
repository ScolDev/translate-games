# Tasks: Speech Dedup, Pause FAB and Adaptive Orientation

## Review Workload Forecast

| Field | Value |
|-------|-------|
| Estimated changed lines | 650-850 |
| 400-line budget risk | High |
| Chained PRs recommended | Yes |
| Suggested split | Single PR (accepted), 3 work-unit commits |
| Delivery strategy | exception-ok |
| Chain strategy | size-exception |

Decision needed before apply: No
Chained PRs recommended: Yes
Chain strategy: size-exception
400-line budget risk: High

### Suggested Work Units

| Unit | Goal | Tasks |
|------|------|-------|
| 1 | Speech dedup | 1.1-1.3 |
| 2 | Pause suppression and FABs | 2.1-2.5 |
| 3 | Portrait support | 3.1-3.6 |

Paths: `M/` = `app/src/main/java/com/ozkan/altyazi/`, `T/` = `app/src/test/java/com/ozkan/altyazi/`. RED/GREEN runs use the local kotlinc+JUnit harness; CI runs `./gradlew testDebugUnitTest --no-daemon`. `[P]` = may run in parallel within its phase; others run in order. Specs override `design.md` where they differ.

## Phase 1: Speech dedup (spec: read-aloud-controls)

- [x] 1.1 RED `T/core/SpeechQueuePolicyTest.kt`: invert flush-repeat test; add Speech deduplication scenarios in both modes, 12-char and 0.90 boundaries, dropped lines not entering window.
- [x] 1.2 RED same file: extension detected on **source**; suffix only if translation also extends, else full; flush speaks full; no new letter/digit is silent.
- [x] 1.3 GREEN/REFACTOR `M/core/SpeechQueuePolicy.kt` `next(text, queue, key = text)` with 2-entry window; `M/tts/Speaker.kt` `speak(text, key)`; `M/ui/MainViewModel.kt` passes source.

## Phase 2: Pause and FABs (spec: detection-pause)

- [x] 2.1 [P] RED `T/core/AdaptiveLayoutTest.kt`: `split`/`compact` boundaries, `seamStackTop` (centered, below picture, no fit).
- [x] 2.2 GREEN create `M/core/AdaptiveLayout.kt` for 2.1.
- [x] 2.3 [P] `M/ui/MainViewModel.kt`: pause cancels `translateJob`/`aiJob`, stops speech; `onCommit` and `present` return when paused; resume resets stabilizer. (Pause suppresses all output)
- [x] 2.4 `M/ui/MainScreen.kt`: Pause/Resume and Settings FABs in the 20 dp gap (`SeamControls`, existing en/tr strings); focus mode shows none. (Floating controls)
- [x] 2.5 `M/ui/TopBar.kt`: remove pause, keep settings. (Top bar and fullscreen controls)
- [x] 2.6 RED then GREEN `T/core/ResumeGateTest.kt`, `M/core/ResumeGate.kt`; `Speaker.silence()` on pause; resume shows but does not speak on-screen text. (Resume does not re-read on-screen text; Pause keeps the spoken-lines memory)

## Phase 3: Adaptive orientation (spec: adaptive-layout)

- [x] 3.1 RED then GREEN: `uprightAspect` for 0/90/180/270 in `T/core/AdaptiveLayoutTest.kt`, `M/core/AdaptiveLayout.kt`.
- [x] 3.2 `M/ui/CameraViewport.kt`: bind use cases once; `DisplayManager.DisplayListener.onDisplayChanged` sets only `ImageAnalysis.targetRotation`; unregister on dispose. Publish `UiState.cameraAspect` in `M/ui/MainViewModel.kt` before the pause check. (Continuity)
- [x] 3.3 `M/ui/MainScreen.kt`: stacked `Column` when taller than wide, movable `pictureCard` retained, camera aspect, `CameraFooter` sizing, `displayCutoutPadding()`. (Translator arrangement)
- [x] 3.4 `M/ui/MainScreen.kt` `FocusLayout` preview sizing for portrait; `M/ui/TopBar.kt` two-row `compact` mode. (Controls stay reachable)
- [x] 3.5 [P] Compact layouts in `M/ui/SourcePicker.kt`, `M/ui/remote/RemotePlayScreen.kt`, `M/ui/obs/ObsScreen.kt`. (Controls stay reachable)
- [x] 3.6 Last: remove `screenOrientation` from `app/src/main/AndroidManifest.xml`. (Unlocked orientation)

## Phase 4: Verification

- [ ] 4.1 CI: `./gradlew testDebugUnitTest assembleRelease` passes.
- [ ] 4.2 Device: rotation (incl. 180°) with camera, Remote Play, OBS; OCR upright; region drag beside FABs; pause during AI translation; focus mode and compact screens in portrait.

Accepted limit: camera ROI keeps normalized coordinates, so it may need redrawing after rotation.
