# Apply progress: tts-reading-controls (batch 1)

Branch `feat/tts-reading-controls`, 6 work-unit commits (groups 1-6). Not pushed.

## Done
Groups 1-6 complete, plus 7.3 (diff 387 insertions / 37 deletions, over 400-line budget by total: label PR size:exception) and 7.4 (both locales have settings_translate, settings_translate_hint, settings_queue_speech, settings_queue_speech_hint, settings_speech_rate, speech_rate_value).

## Not done
- 7.1 / 7.2: Gradle cannot configure locally (no Android SDK: `SDK location not found`, ANDROID_HOME=/home/scol/Android/Sdk does not exist). CI build-apk.yml is authoritative.
- 7.5: manual device checklist.

## TDD evidence
Pure-Kotlin units were compiled and run with the Kotlin 1.9.24 embeddable compiler from the Gradle distribution plus JUnit 4.13.2, with stubs for R and StringRes.
- SpeechQueuePolicyTest: RED (unresolved reference SpeechQueuePolicy) -> GREEN 13/13.
- AppSettingsTest: RED (38 compile errors for new members) -> GREEN 14/14.

## Notes
- SettingsRepository, Speaker, MainViewModel, SettingsSheet, SubtitlePanel are not compile-checked locally.
- 6.3: no new ViewModel setters needed; the sheet uses the existing generic `updateSettings`.
- Passthrough does not add lines to the AI context.
