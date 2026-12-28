# Design: Speech Dedup, Pause FAB and Adaptive Orientation

## Technical Approach

Decisions that can be unit-tested live in pure Kotlin: `SpeechQueuePolicy` (2-entry window keyed on source text) and a new `core/AdaptiveLayout` (split, compact, seam offset, camera aspect). Written test-first. Compose, CameraX and ViewModel changes stay thin. Paths are under `app/src/main/java/com/ozkan/altyazi/`.

## Architecture Decisions

| Topic | Options | Tradeoff | Decision |
|---|---|---|---|
| Dedup key | Translated / source text | AI output varies for the same source | Source key: `next(text, queue, key = text)`; the default keeps the current call sites and tests working |
| Window | Keys only / `(key, spoken)` | Suffix math needs the spoken text | `ArrayDeque<Entry(key, spoken)>`, max 2. Only spoken lines enter it |
| Rule order | Fuzzy first / extension first | A 1-word extension is >= 90% similar | 1) extension, detected on the SOURCE: `key` starts with the newest `key` and is longer → replace newest; added source part without letters or digits → null; flush → `FLUSH(full)`; queue → `ADD(suffix)` when `spoken` also starts with the previous `spoken` (suffix without letters or digits → null), otherwise `ADD(full)`. 2) digits of the key differ from an entry's → not a duplicate of that entry. 3) key >= 12 chars and `TextSimilarity.ratio >= 0.90` against either entry → null. 4) key < 12 chars: equal (ignoring case) to newest key → null. 5) otherwise append and speak |
| Short rule in flush mode | No dedup / exact vs newest | "Yes." recommitted while still on screen | Exact vs newest in both modes (align with spec) |
| Pause gap | Flag only / cancel + guards | A guard alone still lets a job run on | `togglePause` cancels `translateJob`/`aiJob` and stops speech. `onCommit`'s launched block returns early when `paused` (catches in-flight OCR). `present` returns early when `paused` (backup check). Drops the line from history, TV and voice |
| Split decision | `BoxWithConstraints` / `LocalConfiguration` | Subcomposition around the movable `pictureCard` risks moving it across compositions | `LocalConfiguration.screenWidthDp/screenHeightDp` (window size, also correct in multi-window). `BoxWithConstraints` only inside the FAB gap |
| Stacked when | Width < 600 / taller than wide | Landscape phones have about 360 dp of height | `STACKED` iff `heightDp > widthDp`; `compact` iff `widthDp < 600` (TopBar, home cards, headers) |
| FAB host | Overlay with computed offset / 20 dp gap element | Overlay duplicates weight math | Gap element with `zIndex(1f)`; FAB group `wrapContentSize(unbounded = true)` overflows 18 dp into each pane |
| FAB vs region handles | Always centered / below the picture | In landscape the seam runs next to the picture | `AdaptiveLayout.seamStackTop(seam, picture, stack, margin)`: centered if that clears the picture, else just below it if it fits, else centered. Picture height comes from `onSizeChanged`. In portrait the footer separates the picture from the seam |
| Camera in portrait | Lock to landscape / follow rotation | OCR needs upright frames; upright portrait is 9:16 | Only `ImageAnalysis.targetRotation` follows the display rotation, through `DisplayManager.DisplayListener.onDisplayChanged` (also catches 180° flips, a likely existing bug), unregistered on dispose. `PreviewView` rotates the preview itself, so `Preview.targetRotation` is not set. The buffer is not rotated: `imageInfo.rotationDegrees` reflects the target rotation and drives the crop/ROI mapping. Card aspect = upright aspect of the last analyzed frame (`UiState.cameraAspect`), so the FIT_CENTER 1:1 mapping holds, including the 4:3 fallback |
| Display cutout | Ignore / pad | Edge-to-edge with hidden bars, notch over the TopBar in portrait | `displayCutoutPadding()` on the `MainScreen` root |

`core/ResumeGate` mutes the line that is on screen at resume: the first analyzed frame is the baseline; commits matching it (`SpeechQueuePolicy.isSameLine` at the stabilizer's 0.80 grouping threshold, since the baseline is one raw read) are not spoken; the first other commit, or the stabilizer's 5 consecutive blank frames, disarms it (a blank baseline disarms at once). It has no locks: it is only touched on the analysis thread, after the stale check, and `arm()` is queued on `analysisExecutor` before `paused` is cleared.

## Data Flow

```
analysis thread: Commit(text) ──> onCommit: launch(main) { if paused return }
   ──> translateJob ──> present(id, text, translated) { if paused return }
   ──> history, TV, speaker.speak(translated, key = text) ──> policy.next ──> TTS
togglePause(on): paused = true; cancel translateJob and aiJob; speaker.silence() (keeps the window)
togglePause(off): analysis thread: stabilizer.reset(), resumeGate.arm(); paused = false
analysis thread: resumeGate.observe(frame text) ──> Commit(text) ──> onCommit(aloud = resumeGate.shouldSpeak(text))
  ──> present(..., aloud): history and TV always; voice only if aloud
```

The window is reset by `speaker.stop()` (not by pause): `selectSource`, `interruptsSpeech` (speech language, language pair, translation toggle, speak off, queue off), `clearHistory`. Rotation does not reset it: the ViewModel and Speaker survive (`configChanges` includes `orientation|screenSize`).

## Layout

```
Landscape: TopBar
  Row(pad 20) [ Column(w .46){card(onSizeChanged); footer} | Gap 20dp (zIndex 1, BoxWithConstraints){ FAB column at top=seamStackTop } | SubtitlePanel(w .54) ]
Portrait:  TopBar(compact: 2 rows)
  Column(pad 20) [ Column(w .45){card(weight 1, fill=false); footer(no fill)} | Gap 20dp (zIndex 1){ FAB row centered } | SubtitlePanel(w .55) ]
```

- FABs: M3 `FloatingActionButton`, `CircleShape`, 56 dp, 12 dp apart. Pause: `AppColors.Primary` with white icon (`Pause`, `action_pause`); while paused `AppColors.Accent` with black icon (`PlayArrow`, `action_resume`). Settings: `AppColors.SurfaceHigh`, `TextPrimary`, `Settings`, `action_settings`.
- `pictureCard` stays `movableContentOf`, so the camera, Remote Play and OBS previews move between Row and Column without being torn down.
- Region: normalized. Remote Play and OBS are always 16:9, so the region is unchanged. The camera region keeps its coordinates on a rotated frame, so the user adjusts it after rotating.
- `FocusLayout`: same behavior; preview width `min(300 dp, 45% of width)`, top padding derived from the preview height. When compact, the exit button is icon-only so it does not cover the preview.
- `SettingsSheet`: no change (scrolling bottom sheet); check on a device.

## File Changes

| File | Action | Notes |
|---|---|---|
| `core/SpeechQueuePolicy.kt` | Modify | Window, rules, constants `WINDOW=2`, `MIN_FUZZY_LENGTH=12`, `SIMILARITY=0.90` |
| `core/AdaptiveLayout.kt` | Create | `split`, `compact`, `seamStackTop`, `uprightAspect(w, h, rotation)` |
| `tts/Speaker.kt` | Modify | `speak(text, key = text)` |
| `ui/MainViewModel.kt` | Modify | Pass `text` as key; pause cancel and guards; `cameraAspect` published before the pause check in `analyze` |
| `ui/MainScreen.kt` | Modify | Adaptive `TranslatorLayout`, `SeamControls`, camera aspect, `CameraFooter(fill)`, `FocusLayout` sizes, cutout padding |
| `ui/TopBar.kt` | Modify | Remove `paused`/`onTogglePause`; add `compact` (row 2: source control and change-source button, horizontally scrollable; title hidden) |
| `ui/CameraViewport.kt` | Modify | Keep the use cases in remembered state; DisplayListener sets the analysis rotation |
| `ui/SourcePicker.kt` | Modify | Cards in a Column when compact |
| `ui/remote/RemotePlayScreen.kt` | Modify | Compact header uses icon buttons (existing strings); overlay `widthIn(max = 520.dp).fillMaxWidth()` |
| `ui/obs/ObsScreen.kt` | Modify | Port field 110 dp when compact |
| `AndroidManifest.xml` | Modify | Remove `screenOrientation` |
| `core/SpeechQueuePolicyTest.kt`, `core/AdaptiveLayoutTest.kt` | Modify / Create | See below |

No new strings: all labels already exist in en and tr.

## Testing Strategy

| Layer | What | Approach |
|---|---|---|
| Unit (TDD) | Fuzzy drop at >= 0.90 in both modes; A/B/A dropped; third distinct line drops the oldest; digit guard; length floor of 12; extension before fuzzy, replacing the newest entry; dropped lines stay out of the window; `reset`; source key vs translated text; inverted flush-repeat test | JUnit4 `SpeechQueuePolicyTest` |
| Unit (TDD) | `split`/`compact` boundaries; `seamStackTop` (centered, below the picture, overflow); `uprightAspect` for 0/90/180/270 | `AdaptiveLayoutTest` |
| Manual (CI APK) | Rotation with all three sources; camera upright in OCR; region drag next to the FABs; pause during AI translation; focus mode; compact screens | Checklist |

## Migration / Rollout

No migration. Rollback: revert the PR. Partial rollback: restore `sensorLandscape`, or restore the old policy and tests.

## Open Questions

- [x] Short rule (< 12 chars): exact case-insensitive, whitespace-normalized match against the newest entry, in both modes.
- [x] Preview rotation is left to `PreviewView`; `Preview.setTargetRotation` is not used. To be checked on a device (task 4.2).
