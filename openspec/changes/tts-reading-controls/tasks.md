# Tasks: TTS Reading Controls

Delivery: single PR, work-unit commits. Strict TDD active. Test command: `./gradlew testDebugUnitTest --no-daemon`.
Commit messages are conventional commits with no AI attribution and no Co-Authored-By.

## Reconciliation notes (spec vs design; design wins where it satisfies the spec scenarios)

- Dedup comparison is case-insensitive exact-prefix (spec says equal after trim). All spec scenarios still hold.
- Extension suffix cut backs up to the start of a split word (never slices mid-word). A punctuation-only suffix is skipped. Spec scenarios ("Hello" -> "Hello there friend" gives "there friend") still hold.
- Rate coercion: clamp to [0.5, 2.0], NaN or non-finite falls back to 1.1, rounded to 0.1.
- In passthrough the settings sheet hides swap, target chips, the quality group and the AI toggle (spec lists target controls and the quality group; hiding the AI toggle is a design addition).
- Flush mode never uses the dedup policy. Rate changes and stabilizer `Cleared` never stop speech.

## Review Workload Forecast

- Estimated changed lines: about 360 (about 220 production, about 140 test). Under the 400-line budget.
- 400-line budget risk: Low to Medium. The SettingsSheet and MainViewModel edits are the most likely to overrun. Re-check `git diff --stat` before opening the PR.
- Chained PRs recommended: No (single-pr).
- Decision needed before apply: No. If the final diff exceeds 400 lines, label the PR `size:exception` (do not split).

## Group 1: Speech queue policy (pure Kotlin)
Commit: `feat(tts): add speech queue policy with typewriter dedup`

- [x] 1.1 RED: create `app/src/test/java/com/ozkan/altyazi/core/SpeechQueuePolicyTest.kt` covering: flush always returns full text (including repeated identical text); blank returns null and leaves state unchanged; first line with empty state; exact duplicate skipped; case-insensitive duplicate skipped; whitespace-only difference skipped; extension returns only the suffix and state becomes the full new text; extension with only whitespace skipped; punctuation-only suffix skipped; mid-word extension backs up to the word start; shorter line returns full text and becomes state; unrelated line returns full text; `reset()` makes the same text enqueue in full again. Run tests and confirm they fail (compile error or red). (Spec: read-aloud-controls "Typewriter dedup", "Flush mode unchanged", "Events that clear the queue")
- [x] 1.2 GREEN: create `app/src/main/java/com/ozkan/altyazi/core/SpeechQueuePolicy.kt` (`Mode`, `Utterance`, `next(text, queue)`, `reset()`, no Android imports). Run tests until green. (Spec: same requirements)
- [x] 1.3 REFACTOR: tidy names and comments, rerun the suite.

## Group 2: Settings model (pure Kotlin)
Commit: `feat(settings): add queue speech, speech rate and translation toggle settings`

- [x] 2.1 RED: extend `app/src/test/java/com/ozkan/altyazi/data/AppSettingsTest.kt`: defaults (`queueSpeech=false`, `speechRate=1.1`, `translationEnabled=true`); `speechLanguage` is target when on and source when off; `coerceSpeechRate` (below 0.5 gives 0.5, above 2.0 gives 2.0, NaN and infinities give 1.1, 1.5 stays 1.5, rounds to 0.1); `interruptsSpeech(previous)` matrix (speech language change, pair change, `translationEnabled` change, speak off, queueSpeech off all true; speechRate change, speak on, queueSpeech on, unrelated field false); same source and target with translation off is not an error. Confirm red. (Spec: read-aloud-controls "Settings and defaults", "Speech rate bounds"; translation-passthrough "Setting and default", "Effective TTS language", "Same-language validation")
- [x] 2.2 GREEN: modify `app/src/main/java/com/ozkan/altyazi/data/AppSettings.kt`: add the three fields, `speechLanguage`, `interruptsSpeech`, and companion constants `MIN_SPEECH_RATE=0.5f`, `MAX_SPEECH_RATE=2.0f`, `DEFAULT_SPEECH_RATE=1.1f`, `SPEECH_RATE_STEPS=14`, `coerceSpeechRate`. Add a pure "translation required" helper that is false when translation is off. Run tests until green.
- [x] 2.3 REFACTOR: tidy, rerun the full unit suite.

## Group 3: Persistence
Commit: `feat(settings): persist queue speech, speech rate and translation toggle`

- [x] 3.1 Modify `app/src/main/java/com/ozkan/altyazi/data/SettingsRepository.kt`: add keys `translation_enabled`, `queue_speech`, `speech_rate`; read the rate through `coerceSpeechRate`; missing keys fall back to defaults; add setters. (Spec: "Settings and defaults", "Speech rate bounds", "Setting and default")
- [x] 3.2 Run `./gradlew testDebugUnitTest --no-daemon` to confirm nothing regressed.

## Group 4: Speaker adapter and read-aloud wiring
Commit: `feat(tts): queue speech without interrupting and adjustable speech rate`

- [x] 4.1 Modify `app/src/main/java/com/ozkan/altyazi/tts/Speaker.kt`: own a `SpeechQueuePolicy`; add `setQueueMode(Boolean)` and `setRate(Float)` (live `setSpeechRate`, reapplied in `applyLocale()` and on engine creation); `speak` consults the policy only when `voiceReady`; unique ids `"subtitle-$seq"`; `QUEUE_FLUSH` or `QUEUE_ADD` by mode; `stop()` = `tts.stop()` + `policy.reset()`. Main thread only, no progress listener. (Spec: "Queue mode never interrupts", "Rate applied live", "Flush mode unchanged")
- [x] 4.2 Modify the `MainViewModel` settings collector in `app/src/main/java/com/ozkan/altyazi/ui/MainViewModel.kt`: call `speaker.setRate` and `speaker.setQueueMode` before `setEnabled`; `if (!first && s.interruptsSpeech(previous)) speaker.stop()`; explicit `speaker.stop()` on pause, `selectSource` (including unselect) and `clearHistory`; stabilizer `Cleared` and rate changes do not stop. (Spec: "Events that clear the queue", "Events that do not clear the queue")

## Group 5: Translation passthrough
Commit: `feat(translate): add passthrough mode that reads source subtitles without translation`

- [x] 5.1 Add `LineOrigin.ORIGINAL` in `app/src/main/java/com/ozkan/altyazi/translate/GameTranslation.kt`. (Spec: "Display and TV output")
- [x] 5.2 Modify `app/src/main/java/com/ozkan/altyazi/ui/SubtitlePanel.kt`: hide the original line and the translation badge for `ORIGINAL` so text shows once. (Spec: "On-screen")
- [x] 5.3 Modify `MainViewModel.onCommit`: when `translationEnabled` is false, short-circuit with `SubtitleText.toSentenceCase` cleaning (same speaker-split and sentence-case as the pipeline), then `present(id, text, spoken, ORIGINAL, Metrics(ocrMs, 0))`; no engine, model download or AI call. The TV receives the original text. (Spec: "No translation work in passthrough", "Text cleaning", "Display and TV output", "Speech in passthrough")
- [x] 5.4 Modify the settings collector: `setLanguage(s.speechLanguage.key)` on change; `translator.prepare` only when `translationEnabled && (first || pairChanged || re-enabled)`; effective AI = `aiTranslation && translationEnabled` with enable/disable on change; on `translationEnabled` change cancel `translateJob` and `aiJob`, `stabilizer.reset()`, `aiContext.clear()`, hide the download prompt, call `publishModelState()`. (Spec: "Toggle transitions", "Effective TTS language")
- [x] 5.5 `publishModelState()` shows `ModelState.Ready` and sets `modelReady = true` when translation is off; the `translator.state` collector stores `translatorState`; `showDownloadPrompt` only when `translationEnabled`. (Spec: "Model missing", "Toggle transitions")

## Group 6: Settings UI and strings
Commit: `feat(ui): add translate toggle, queue speech toggle and speech rate slider`

- [x] 6.1 Add strings to `app/src/main/res/values/strings.xml` and `app/src/main/res/values-tr/strings.xml`: translate toggle label and hint, queue-speech label and hint, speech-rate label (value shown as `%.1fx`). Each key must exist in both locales. (Spec: both "Localization" requirements)
- [x] 6.2 Modify `app/src/main/java/com/ozkan/altyazi/ui/SettingsSheet.kt`: "Translate subtitles" `SwitchRow` at the top of the Translation group; when off show source chips plus hint only and hide swap, target chips, the quality group and the AI toggle; under speak add the queue `SwitchRow` plus hint and a rate `Slider` (text-size pattern, `steps = SPEECH_RATE_STEPS`, range from constants); both hidden while speak is off; voice-missing hint uses `speechLanguage`; existing same-language prevention in translation-on mode stays unchanged. (Spec: "Control visibility", "Controls visibility in passthrough", "Voice-missing hint")
- [x] 6.3 Wire ViewModel setters for the new settings from the sheet callbacks (toggle, queue, rate).

## Group 7: Verification
No commit unless fixes are needed (use `fix(...)` commits scoped to the unit they repair).

- [x] 7.1 Run `./gradlew testDebugUnitTest --no-daemon` locally and confirm all unit tests pass.
- [x] 7.2 Local compile check if possible: `./gradlew compileDebugKotlin --no-daemon`. If the build fails on missing submodules, run `git submodule update --init --depth 1 third_party/couchsubs` (and `third_party/chiaki-ng` only if required). The native chiaki build may make a full local `assembleDebug` impossible. In that case the CI `build-apk.yml` is the authoritative build; push the branch and check the CI result.
- [x] 7.3 Check `git diff --stat` against the 400-line budget; if over, mark the PR `size:exception` and do not split.
- [x] 7.4 Confirm both locale files contain every new string key.
- [ ] 7.5 Manual on-device checklist using the CI APK artifact:
  - [ ] Fresh install: defaults behave as before (flush mode, rate 1.1x, translation on).
  - [ ] Speak off: queue toggle and rate slider are hidden. Speak on: both are shown.
  - [ ] Queue mode on: a new line does not cut the current speech and typewriter growth does not repeat earlier words.
  - [ ] Queue mode off: each new line flushes and speaks in full.
  - [ ] Rate slider: bounds 0.5x to 2.0x in 0.1 steps; the change is audible on the next line and persists after an app restart; changing the rate does not clear the queue.
  - [ ] Clearing events stop speech and empty the queue: pause, source change or unselect, speak off, queue off, language change, translate toggle, clear history. The same text after a clear is spoken in full.
  - [ ] Stabilizer clear (subtitle disappears) does not cut queued speech.
  - [ ] Translate off on a fresh install with no model downloaded: the pipeline runs, no download prompt, no AI load, text shown once, spoken in the source language.
  - [ ] Translate off: TV (CouchSubs app) receives the original text; target chips, swap, quality group and AI toggle are hidden. Turning translation back on shows them again and re-prepares the translator.
  - [ ] Voice-missing hint names the source language label in passthrough and the target label otherwise.
  - [ ] Turkish locale shows all new strings.
