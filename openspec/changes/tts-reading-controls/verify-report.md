# Verify Report: tts-reading-controls

**Verdict**: PASS WITH WARNINGS (0 CRITICAL, 2 WARNING, 3 SUGGESTION)

## Test evidence (strict TDD)
- `SpeechQueuePolicyTest` (13) and `AppSettingsTest` (14) pass: 27/27.
- They were run with a kotlinc + JUnit harness because no Android SDK is installed locally.
- RED → GREEN evidence is recorded in `apply-progress.md`.
- Gradle `testDebugUnitTest` and the full compile are delegated to CI (`build-apk.yml`) on PR #1.

## Static compile review
No unresolved references or missing resources were found:
- The `LineOrigin` `when` is exhaustive (`SubtitlePanel.kt`).
- The imports in `SettingsSheet`, `SettingsRepository`, `MainViewModel` and `Speaker` are present.
- All 6 new strings exist in both `values` and `values-tr`.

## Warnings
1. **Model readiness can be briefly stale on re-enable.** This happens when translation is turned back on after the language pair changed while it was off. `modelReady` may be `true` for a moment before the translator state moves to `Checking`/`NeedsDownload`. It corrects itself.
2. **Same source and target on re-enable.** If source == target was stored while translation was off, turning translation back on calls `translator.prepare(source, source)`. Whether ML Kit handles this needs to be checked on a device.

## Suggestions
1. Add a round-trip test for `SettingsRepository`.
2. The PR needs `size:exception` (~424 changed lines).
3. Flush mode now collapses internal whitespace before speaking. This has no audible effect.

## Fresh review notes (R3)
- Typewriter suffix dedup rarely applies on the translated path, because each growth re-translates the whole sentence. It is reliable in passthrough. This is documented in the PR.
- A partial-word extension (e.g. `Hel` → `Hello world`) replays from the word start.
- The `translationRequired` alias duplicates `translationEnabled`.

## Spec compliance
All read-aloud-controls and translation-passthrough requirements trace to code. Warnings 1–2 above are runtime edge cases.

## Remaining
- 7.1 and 7.2: CI compile + unit tests.
- 7.5: manual on-device checklist.
- Then `sdd-archive`.
