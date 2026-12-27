# Proposal: TTS Reading Controls

## Intent

Read-aloud is cut on every new subtitle (`QUEUE_FLUSH`), its speed is hardcoded (1.1x), and players who understand the source language cannot simply hear it read, because source == target is forbidden. Users want uninterrupted, adjustable read-aloud and an optional no-translation mode with lower latency.

## Scope

### In Scope
- **Queue speech** toggle (default off): unbounded `QUEUE_ADD`; typewriter dedup (skip exact repeats, enqueue only the new suffix of an extension). Flush mode unchanged.
- **Speech rate** slider: 0.5x-2.0x, step 0.1, default 1.1x, applied live to subsequent utterances.
- **Translate** toggle (default on): off = passthrough; source text cleaned (`SubtitleText`) and spoken in the source language; no translator/AI/model download; TV receives the original text.
- Queue toggle and slider visible only when speak is on; target/quality controls hidden or disabled in passthrough.
- Strings in `values` and `values-tr`.

### Out of Scope
- Queue cap or catch-up skipping; voice/pitch selection; CI changes; data migration.

## Capabilities

### New Capabilities
- `read-aloud-controls`: queue vs flush, typewriter dedup, queue clearing rules, rate bounds and persistence.
- `translation-passthrough`: translation-off mode, TTS language, pipeline bypass, display/TV output.

### Modified Capabilities
- None (no existing specs in `openspec/specs/`).

## Approach

- `AppSettings`: `queueSpeech=false`, `speechRate=1.1f`, `translationEnabled=true`; pure helpers (effective TTS language, translation required); `SettingsRepository` clamps rate on read.
- Pure-Kotlin speech queue policy (dedup/suffix) unit-tested first (strict TDD).
- `Speaker`: configurable rate and queue mode, unique utterance ids.
- `MainViewModel`: queue cleared on pause, source change/unselect, speak off, queue-mode off, language change, passthrough toggle, `clearHistory` — NOT on stabilizer `Cleared` or rate change. Passthrough bypasses `onCommit` engines and treats the model as ready.
- UI reuses `SwitchRow` (functionally equal to the requested checkbox) and the text-size slider pattern.
- New `LineOrigin` value (e.g. `ORIGINAL`) left to design.

## Affected Areas

| Area | Impact | Description |
|------|--------|-------------|
| `app/src/main/java/com/ozkan/altyazi/tts/Speaker.kt` | Modified | Rate, queue mode, ids |
| `app/src/main/java/com/ozkan/altyazi/ui/MainViewModel.kt` | Modified | Queue clearing, passthrough |
| `app/src/main/java/com/ozkan/altyazi/data/AppSettings.kt`, `SettingsRepository.kt` | Modified | New settings |
| `app/src/main/java/com/ozkan/altyazi/ui/SettingsSheet.kt` | Modified | Toggles, slider |
| `app/src/main/java/com/ozkan/altyazi/core/` | New | Speech queue policy |
| `app/src/main/res/values*/strings.xml` | Modified | en + tr |
| `app/src/test/...` | New/Modified | Unit tests |

## Risks

| Risk | Likelihood | Mitigation |
|------|------------|------------|
| Unbounded queue drifts behind screen | High | User-requested; clear on listed events; documented |
| Typewriter re-speaking | Med | Suffix dedup policy |
| Passthrough toggled mid-session leaves stale jobs/context | Med | Cancel jobs, reset stabilizer, clear `aiContext`, re-prepare on re-enable |
| Diff exceeds 400 lines | Med | Single PR with `size:exception` |

## Rollback Plan

Revert the single PR. New DataStore keys are ignored by the old build; defaults equal current behavior.

## Dependencies

- None. Release APK from existing `build-apk.yml`.

## Success Criteria

- [ ] Queue on: no utterance is cut by new subtitles; typewriter lines not repeated.
- [ ] Rate change audible on the next utterance; persists across restarts.
- [ ] Translation off: source read aloud, no model download, no translation latency.
- [ ] Defaults reproduce current behavior.
- [ ] `./gradlew testDebugUnitTest` green; CI APK installs on device.
