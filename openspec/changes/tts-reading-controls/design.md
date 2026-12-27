# Design: TTS Reading Controls

## Technical Approach

Push every decision that can be unit-tested into pure Kotlin (`core/SpeechQueuePolicy`, `AppSettings` helpers and constants), keep `Speaker` a thin Android adapter, and keep `MainViewModel` as the only orchestrator. Passthrough is a short-circuit at the top of the existing `onCommit` job plus gating in the settings collector. No `TranslationEngine` refactor.

## Architecture Decisions

| Topic | Options | Tradeoff | Decision |
|---|---|---|---|
| Dedup/queue logic location | In `Speaker` / in ViewModel / pure class | Android classes are not unit-testable | `core/SpeechQueuePolicy` (pure), owned by `Speaker` |
| Typewriter dedup | Exact repeats only / suffix of extension / fuzzy 80% like `lineIdFor` | Fuzzy cut can slice mid-word on OCR drift | Case-insensitive exact prefix; cut backs up to the start of a split word; punctuation-only suffix skipped |
| Flush mode | Also dedup / unchanged | Dedup would change current behavior | Unchanged: always full text, `QUEUE_FLUSH` |
| `UtteranceProgressListener` / pending counter | Track pending / none | Queue is unbounded, so nothing reads the count; a listener adds binder-thread state | None. Unique ids only (`"subtitle-$seq"`) |
| Rate application | Recreate engine / `setSpeechRate` live | Android captures rate per `speak()` call | `setRate()` calls `setSpeechRate` live; `applyLocale()` reapplies stored rate. Already-queued utterances keep their old rate |
| Rate bounds | Literals in UI / companion constants | Follows `MIN_TEXT_SP` pattern | `AppSettings` companion constants + `coerceSpeechRate()` (clamp, NaN to default, round to 0.1) |
| Which events stop speech | Scattered checks / pure predicate | Settings-driven cases become testable | `AppSettings.interruptsSpeech(previous)` for settings; explicit `speaker.stop()` for pause, `selectSource`, `clearHistory` |
| Passthrough origin | Reuse `FAST` / new `ORIGINAL` | `FAST` cannot suppress the duplicate original line | Add `LineOrigin.ORIGINAL` |
| Passthrough model state | Fake translator state / UI override | Override is local to the ViewModel | `publishModelState()` shows `ModelState.Ready` and sets `modelReady = true` when translation is off |
| AI in passthrough | Keep loaded / disable | 2.6 GB model is useless without translation | Effective AI = `aiTranslation && translationEnabled`; enable/disable on change |

## Data Flow

```
OCR -> Stabilizer.Commit(text) -> onCommit
   translationEnabled == false:
     spoken = SubtitleText.toSentenceCase(text, english)
     present(id, text, spoken, ORIGINAL, Metrics(ocrMs, 0))
   else: packs -> online -> AI -> ML Kit (unchanged)
present -> showLine + tv.subtitle(translated) + speaker.speak(translated)
Speaker.speak -> voiceReady? -> policy.next(text, queueMode)
              -> null (skip) | Utterance(text, FLUSH|ADD) -> tts.speak(..., "subtitle-$seq")
```

## Component Contracts

```kotlin
// core/SpeechQueuePolicy.kt (no Android imports)
class SpeechQueuePolicy {
    enum class Mode { FLUSH, ADD }
    data class Utterance(val text: String, val mode: Mode)
    /** Blank -> null. FLUSH: full text. ADD: exact repeat -> null; extension -> suffix; else full text. Records last text. */
    fun next(text: String, queue: Boolean): Utterance?
    fun reset()
}
// AppSettings additions
val queueSpeech = false; val speechRate = DEFAULT_SPEECH_RATE; val translationEnabled = true
val speechLanguage: Language get() = if (translationEnabled) targetLanguage else sourceLanguage
/** True if speech language/pair, translationEnabled changed, or speak/queueSpeech turned off. Rate never. */
fun interruptsSpeech(previous: AppSettings): Boolean
companion: MIN_SPEECH_RATE = 0.5f, MAX_SPEECH_RATE = 2.0f, DEFAULT_SPEECH_RATE = 1.1f,
           SPEECH_RATE_STEPS = 14, fun coerceSpeechRate(value: Float): Float
```

- `Speaker`: `setQueueMode(Boolean)`, `setRate(Float)`; `speak` consults policy only when `voiceReady`; `stop()` = `tts.stop()` + `policy.reset()`. All calls stay on the main thread.
- `MainViewModel` collector: `speaker.setRate`/`setQueueMode` before `setEnabled`; `setLanguage(s.speechLanguage.key)` on change; `translator.prepare` only if `translationEnabled && (first || pairChanged || re-enabled)`; on `translationEnabled` change: cancel `translateJob`/`aiJob`, `stabilizer.reset()`, `aiContext.clear()`, hide download prompt, `publishModelState()`; `if (!first && s.interruptsSpeech(previous)) speaker.stop()`. Stabilizer `Cleared` and rate changes do NOT stop.
- `translator.state` collector stores `translatorState`; `showDownloadPrompt` only when `translationEnabled`.
- `SubtitlePanel`: original line hidden for `ORIGINAL` (single line on screen).
- `SettingsSheet`: "Translate subtitles" `SwitchRow` at top of the Translation group; off shows source chips + hint only, hides swap, target chips, the quality group and the AI toggle. Under speak: queue `SwitchRow` + hint and rate `Slider` (text-size pattern, `steps = SPEECH_RATE_STEPS`, value label `%.1fx`). Voice-missing hint uses `speechLanguage`.
- `SettingsRepository` keys: `translation_enabled`, `queue_speech`, `speech_rate` (read through `coerceSpeechRate`).

## File Changes

| File | Action | Est. lines |
|---|---|---|
| `app/src/main/java/com/ozkan/altyazi/core/SpeechQueuePolicy.kt` | Create | 45 |
| `app/src/test/java/com/ozkan/altyazi/core/SpeechQueuePolicyTest.kt` | Create | 90 |
| `app/src/main/java/com/ozkan/altyazi/data/AppSettings.kt` | Modify | 30 |
| `app/src/test/java/com/ozkan/altyazi/data/AppSettingsTest.kt` | Modify | 50 |
| `app/src/main/java/com/ozkan/altyazi/data/SettingsRepository.kt` | Modify | 9 |
| `app/src/main/java/com/ozkan/altyazi/tts/Speaker.kt` | Modify | 20 |
| `app/src/main/java/com/ozkan/altyazi/ui/MainViewModel.kt` | Modify | 50 |
| `app/src/main/java/com/ozkan/altyazi/translate/GameTranslation.kt` | Modify | 1 |
| `app/src/main/java/com/ozkan/altyazi/ui/SubtitlePanel.kt` | Modify | 3 |
| `app/src/main/java/com/ozkan/altyazi/ui/SettingsSheet.kt` | Modify | 50 |
| `app/src/main/res/values/strings.xml`, `values-tr/strings.xml` | Modify | 12 |

Total about 360 changed lines (about 220 production, 140 test): under 400, single PR.

## Testing Strategy

| Layer | What | Approach |
|---|---|---|
| Unit (TDD first) | `SpeechQueuePolicy`: flush always full; exact/case-insensitive repeat skipped; suffix; mid-word backup; punctuation-only suffix skipped; unrelated text full; blank; reset | JUnit4 |
| Unit | `AppSettings`: defaults equal current behavior, `speechLanguage`, `coerceSpeechRate` (bounds, NaN, rounding), `interruptsSpeech` matrix | JUnit4 |
| Manual (device, CI APK) | Queue uninterrupted, rate audible next line and persisted, passthrough on fresh install without model download, mid-session toggles, TV text | Checklist |

## Migration / Rollout

No migration. Missing keys fall back to defaults that reproduce current behavior. Rollback: revert the PR; the old build ignores the new keys.

## Open Questions

- None blocking. Accepted limitation: translated typewriter lines whose new translation rewrites earlier words are spoken in full again.
