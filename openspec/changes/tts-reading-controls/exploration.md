# Exploration: tts-reading-controls

> Persisted by sdd-propose from the sdd-explore handoff (sdd-explore cannot write files).

## User Request

1. Settings toggle to enable "queue speech": while read-aloud is on, speech must NOT be cut when new text arrives. Utterances keep queuing regardless of how many pile up; read-aloud must never be interrupted.
2. Slider to change the read-aloud speed (currently hardcoded).
3. Toggle to disable translation: the selected source language is read aloud directly (today source == target is forbidden). Also reduces latency by skipping translation.
4. Ship in a single PR; release APK comes from the existing GitHub Actions workflow (`build-apk.yml` runs `./gradlew testDebugUnitTest assembleRelease` on PRs, uploads `SubtitleTranslator-apk`, signed with committed `keystore/sideload.jks`). No CI change needed.

## Current State

### TTS — `app/src/main/java/com/ozkan/altyazi/tts/Speaker.kt` (61 lines)
- Lazy `TextToSpeech` created in `setEnabled(true)` (L26-33).
- `speak()` (L40-42) uses `QUEUE_FLUSH` with constant utteranceId `"subtitle"`; no `UtteranceProgressListener`.
- Speech rate hardcoded in `applyLocale()` L58: `setSpeechRate(1.1f)`, reapplied on language change.
- `setLanguage` L35-38, default `tr-TR`. `stop()` L44-46.
- `speak` silently dropped before `voiceReady` (L41).

### MainViewModel — `app/src/main/java/com/ozkan/altyazi/ui/MainViewModel.kt`
- Settings collector L150-172: L160 `speaker.setLanguage(target)`, L161 `setEnabled(speak)`, `translator.prepare` L156-159, `ai.enable` L163-165; `modelReady` derived from `translator.state` L174-178.
- `analyze` L276 / `onStreamFrame` L296 return early unless `modelReady`.
- `onCommit` L383-414 engines: `game.lookup` packs L391-395, `game.translateOnline` L397-405, `translateWithAi` L406-409 / L471-490, `translateFast`/`translate` L410 / L499-508 (incl. sentence layer).
- `present()` L417-423: `tv.subtitle` L419, `aiContext` L420-421, `speaker.speak` L422.
- `lineIdFor` L431-437 reuses id for typewriter extensions.
- `speaker.stop` on pause L525; `requiredHits`/`aiActive` L340; `Cleared` event L343-346; `selectSource(null)` L210; `shutdown` L571.
- `LineOrigin` enum in `translate/GameTranslation.kt` L32: `PACK, ONLINE, AI, FAST`; rendered in `ui/SubtitlePanel.kt` L148-150.

### Settings
- `data/AppSettings.kt` L116-146 (`speak` L123); companion constants L175-190 (e.g. `MIN_TEXT_SP`/`MAX_TEXT_SP`); `withSource`/`withTarget`/`swapped` L160-173 prevent same language; `gameTranslationPair` L150.
- `data/SettingsRepository.kt`: Keys L27-56, `toSettings` L67-111 (coerceIn pattern, same-language validation L82-85), write L113-145.
- `ui/SettingsSheet.kt`: Translation group L123-142, quality group L145-148, text-size slider pattern L158-175, Behavior group L204-220 (`settings_speak` L212, voice-missing hint L213-215 uses target label), `SwitchRow` L528-536.
- Strings: `res/values/strings.xml` (L70-71) and `res/values-tr/strings.xml` (L63-64) — both locales required.
- UI `modelState` consumers: `MainScreen.kt` L117-121, L412-414; `TopBar.kt` L205-225 `ModelStatusPill`. `SubtitlePanel.kt` shows original + translated (`showOriginal`).

### Tests
- JUnit4 in `app/src/test/java/com/ozkan/altyazi/` (`data/AppSettingsTest.kt`, `core/SubtitleStabilizerTest.kt`, `core/SubtitleTextTest.kt`, `core/AiPromptTest.kt`, ...).
- No tests for `Speaker`, `SettingsRepository`, or `MainViewModel`.

## Risks

- Typewriter text re-spoken under `QUEUE_ADD` (each extension would be enqueued as a full new line).
- Unbounded queue causes latency drift behind on-screen text.
- `UtteranceProgressListener` callbacks arrive on binder threads (use atomics if tracked).
- Unique utterance ids needed under `QUEUE_ADD`.
- Toggling passthrough mid-session must cancel translate/AI jobs, reset the stabilizer, clear `aiContext`, and re-prepare the translator when re-enabled.
- Diff size estimated ~250-400 changed lines (borderline vs 400-line budget).
