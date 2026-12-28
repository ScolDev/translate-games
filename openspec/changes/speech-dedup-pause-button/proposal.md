# Proposal: Speech Dedup, Pause FAB and Adaptive Orientation

## Intent

- TTS repeats the same line (OCR recommits, A/B/A alternation, AI translation variance); flush mode has no dedup.
- Pausing in game menus means reaching a small TopBar icon; in-flight translations can still be spoken after pause.
- The TopBar settings gear is hard to find.
- Orientation is locked to landscape; portrait/narrow screens are unusable.

## Scope

### In Scope
- Fuzzy speech dedup in `SpeechQueuePolicy`: window = last 2 spoken texts, keyed on SOURCE text; typewriter extension first; drop if `TextSimilarity.ratio >= 0.90` and length >= 12; differing digits never duplicates; < 12 chars keeps current rule. Both flush and queue modes. Voice only.
- Round Material FABs (Pause/Resume, Settings) centered on the picture/subtitle boundary.
- Pause closes the in-flight gap: cancel translate/AI jobs, guard `onCommit`/`present` while paused.
- Remove TopBar pause; keep TopBar gear; focus mode unchanged.
- Remove `sensorLandscape`; portrait = picture top, FABs middle, subtitles bottom. Home cards, `RemotePlayScreen`, `ObsScreen` adapt.
- en + tr strings for any new labels.

### Out of Scope
- Dedup in history panel or TV; time-based window expiry.
- Stabilizer tuning; FAB in focus mode; tablet-specific layouts.

## Capabilities

### New Capabilities
- `detection-pause`: Pause/Resume and Settings FABs, in-flight suppression, TopBar pause removal.
- `adaptive-layout`: unlocked orientation, portrait/landscape translator, home and connect screen layouts, preview continuity across rotation.

### Modified Capabilities
- `read-aloud-controls`: "Flush mode unchanged" and "Typewriter dedup in queue mode" replaced by fuzzy 2-entry source-keyed dedup in both modes.

## Approach

- Pure policy: `next(spoken, sourceKey)`; dropped duplicates do not enter the window; extension replaces newest entry. TDD in `SpeechQueuePolicyTest`.
- `Speaker.speak` takes the source key; `MainViewModel` passes `text`.
- Layout: `BoxWithConstraints` picks `Row`/`Column`; FAB pair lives in the 20 dp gap element (`requiredSize` + `zIndex`).
- `configChanges` already includes `orientation|screenSize`: no recreation, so camera/Remote Play/OBS sessions survive; region selector must recompute against new preview bounds.

## Affected Areas

| Area | Impact | Description |
|------|--------|-------------|
| `core/SpeechQueuePolicy.kt` | Modified | Fuzzy window, digit guard |
| `tts/Speaker.kt` | Modified | Source key param |
| `ui/MainViewModel.kt` | Modified | Pass source; pause guard, job cancel |
| `ui/MainScreen.kt` | Modified | FABs, adaptive layout, TopBar pause removed |
| `ui/` home, `RemotePlayScreen`, `ObsScreen` | Modified | Portrait layouts |
| `AndroidManifest.xml` | Modified | Drop `screenOrientation` |
| `res/values`, `res/values-tr` | Modified | New strings |
| `SpeechQueuePolicyTest.kt` | Modified | New cases; flush-repeat test inverted |

## Risks

| Risk | Likelihood | Mitigation |
|------|------------|------------|
| Meaningful near-identical lines dropped | Med | 12-char floor, digit guard, voice-only |
| Rotation breaks preview/region mapping | Med | Device check per source |
| FAB overlaps region-selector drag | Med | Gap placement, device check |
| Compose/ViewModel untested locally | High | Policy TDD; CI build |

## Rollback Plan

Single PR revert. Partial: restore `sensorLandscape` line to re-lock orientation; restore old `SpeechQueuePolicy` + tests to disable dedup. No persisted data changes.

## Dependencies

- `read-aloud-controls` delta still in unarchived `changes/tts-reading-controls`; the MODIFIED delta targets it.

## Success Criteria

- [ ] Repeated/alternating similar lines (>= 12 chars, >= 90%) are spoken once in both modes; history still shows them.
- [ ] Pause stops all speech, including in-flight translations; FABs reachable in both orientations.
- [ ] Rotation keeps all three sources and region selector working.
- [ ] `./gradlew testDebugUnitTest assembleRelease` passes in CI.
