# Apply progress: speech-dedup-pause-button (batch 1)

Branch `feat/speech-dedup-pause-button`. Delivery: single PR with `size:exception` (about 650 insertions and 130 deletions under `app/`). Not pushed, no PR.

## Status

15 of 17 tasks done (1.1-3.6, including 2.6 from the resume fix). Pending: 4.1 (needs CI) and 4.2 (manual, on a device).

## Commits

| Commit | Content |
|---|---|
| 80eb67c | feat(tts): skip lines that were just read aloud (phase 1) |
| f42b772 | feat(ui): add floating pause and settings buttons and suppress output while paused (phase 2) |
| 41c8f4c | feat(ui): support portrait orientation with adaptive layouts (phase 3) |

## How it was verified locally

No Android SDK is installed, so Gradle `testDebugUnitTest` and `assembleRelease` were NOT run.

- Unit tests: the kotlinc 2.4.0 + JUnit 4.13.2 harness from `obs-local-capture`, same scope (`core/`, `data/AppSettings`, pure `obs/` files and `ObsClient`). Baseline 149/149, final 178/178. `couchsubs/` and `remote/` tests were not run (untouched).
- Compile check: all `app/src/main` Kotlin with the Compose compiler plugin against Robolectric `android-all` and dependency jars, with a generated `R`. Passes. `android-all` annotations mark `getSystemService` results nullable, so `cameraManager` and `displays` were patched with `!!` in a scratch copy only.
- Manifest: parsed as XML only.
- Not covered: aapt resources, manifest merge, lint, R8, any runtime or visual behavior (ViewModel, Compose, CameraX).

## TDD cycle evidence

| Task | Test file | Layer | Safety net | RED | GREEN | Triangulate | Refactor |
|---|---|---|---|---|---|---|---|
| 1.1 | SpeechQueuePolicyTest | Unit | 149/149 | Compile failure: no `key` parameter | 170/170 | Both modes, 12-char and 0.90 boundaries, digits, window | None needed |
| 1.2 | SpeechQueuePolicyTest | Unit | 149/149 | Same run as 1.1 | 170/170 | 8 extension cases | None needed |
| 1.3 | (implementation of 1.1/1.2); `Speaker`, ViewModel wiring untested | Unit / adapter | 149/149 | Covered above | 170/170, compile check | - | - |
| 2.1, 2.2 | AdaptiveLayoutTest | Unit | N/A (new) | Unresolved `AdaptiveLayout` | 176/176 | 6 cases | None needed |
| 2.3 | none (ViewModel) | - | 176/176 | No test | Compile check only | - | - |
| 2.4, 2.5 | none (UI) | - | 176/176 | No test | Compile check only | - | - |
| 3.1 | AdaptiveLayoutTest | Unit | 176/176 | Unresolved `uprightAspect` | 178/178 | 0, 90, 180, 270 degrees | None needed |
| 3.2-3.5 | none (UI, CameraX) | - | 178/178 | No test | Compile check only | - | - |
| 3.6 | none (manifest) | - | - | No test | XML parse only | - | - |

## Deviations and notes

- design.md updated: extension detected on the source (spec rule), only `ImageAnalysis.targetRotation` follows the display.
- Pause: beyond the design's guards, `analyzeCrop` drops a frame whose recognition spanned a pause (`pauseCount`), before the stabilizer. Without it, a pause and resume during OCR could still commit pre-pause text.
- Fullscreen on narrow screens: the exit button is icon-only, so it does not cover the preview.
- The connection overlay on the Remote Play screen now fills up to 520 dp in every orientation (before: content-sized, 420-520 dp).
- No new strings.
- `PairDialog` and `TvInstallDialog` needed no change: they scroll and are limited to the window width.

## Risks for verify

- All layout work is unseen: check seam button overlap, portrait sizes (the 9:16 camera picture is small on phones) and compact top bar on a device.
- The camera crop relies on `rotationDegrees` following `targetRotation`; verify OCR at all four rotations.
- A source extension of one stray OCR letter whose translation changes is spoken again in full (follows the spec order: extension before similarity).
- The camera region keeps normalized coordinates and may need redrawing after rotation (accepted).

## Remaining

- [ ] 4.1 CI `testDebugUnitTest assembleRelease` (PR or manual dispatch).
- [ ] 4.2 Manual checklist on a device with the CI APK.

## Review fixes

Fixes from a fresh-context review, applied on top of phase 3. Delivery is unchanged (single PR, `size:exception`).

| Commit | Finding | Fix |
|---|---|---|
| 25516ae | Blocker: at about 600-900 dp the top bar squeezed Fullscreen and Settings to almost no width | Non-compact app name, source controls and status pill share one weighted, horizontally scrolling row, so the buttons are measured first. The pill stays at the end when there is room. |
| d21de36 | A translation from the previous source, or pending when history was cleared, could still be shown and spoken | `selectSource` and `clearHistory` cancel `translateJob` and `aiJob`; `selectSource` bumps the generation counter. |
| d21de36 | A pause and resume between the OCR check and the main-thread commit went unnoticed | `pauseCount` is now `generation`. It is captured when a frame is taken in (also covers queued stream and OBS frames) and checked again after OCR and inside `onCommit`. |
| f728892 | Side-by-side layout: the floating buttons could cover footer text | The footer has `SEAM_OVERHANG` end padding. |

TDD: no RED/GREEN cycle for these fixes. All of them are in ViewModel or Compose code, which has no test harness. Verification: 178/178 unit tests with the local kotlinc + JUnit harness (unchanged count) and the compile check of all `app/src/main` Kotlin (exit 0). Layout and timing behavior have not been run; add to the manual checklist (4.2): top bar at 600-900 dp for all three sources, footer next to the floating buttons, and switching source while a translation is pending.

## Resume fix

Device testing: after pause and resume, the app read the last line again. Causes: `togglePause` called `speaker.stop()`, which cleared the dedup window, and `stabilizer.reset()` on resume committed the on-screen subtitle as new.

Commit: `fix(tts): do not re-read on-screen text after resuming`.

- `core/ResumeGate`: the first frame after resume is the baseline; matching commits are shown but not spoken.
- `SpeechQueuePolicy.isSameLine`: the dedup matching rule, now shared with the gate.
- `Speaker.silence()`: used by pause; keeps the dedup window.
- `MainViewModel`: the gate and the resume-time `stabilizer.reset()` run on the analysis thread.

| Task | Test file | Layer | Safety net | RED | GREEN | Triangulate | Refactor |
|---|---|---|---|---|---|---|---|
| 2.6 | ResumeGateTest | Unit | 178/178 | Unresolved `ResumeGate` | 191/191 | 13 cases | `isSameLine` extracted, covered by existing policy tests |

Compile check of all `app/src/main` Kotlin: exit 0. The `Speaker` and ViewModel wiring has no test and was not run on a device.

Review follow-up (commit `fix(tts): match the resume baseline like the stabilizer`): the gate matches at the stabilizer's 0.80 grouping threshold and needs 5 consecutive blank frames to disarm, with both constants shared from `SubtitleStabilizer`. RED: 3 of 194 tests failing; GREEN: 194/194; compile check exit 0.

Limits: a first read less than 80% similar to the committed line still lets it be spoken unless the dedup window holds it. A typewriter line that grows by less than about a quarter after resuming still counts as the baseline and is not spoken.
