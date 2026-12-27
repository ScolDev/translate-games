# Delta Spec: translation-passthrough

New capability. A `translationEnabled` setting; when off, source text is cleaned, shown, and spoken in the source language with no translation.

## ADDED Requirements

### Requirement: Setting and default

The system SHALL expose `translationEnabled` (Boolean, default `true`), persisted across restarts. The default MUST preserve current behavior.

#### Scenario: Existing user
- GIVEN no stored value
- WHEN settings are read
- THEN `translationEnabled` is `true`

### Requirement: Effective TTS language

The effective TTS language SHALL be the target language when translation is on, and the source language when translation is off. This MUST be exposed as a pure helper, along with a pure "translation required" helper that is `false` when translation is off.

#### Scenario: Translation on
- GIVEN source "en", target "tr", translation on
- WHEN the TTS language is resolved
- THEN it is "tr"

#### Scenario: Translation off
- GIVEN source "en", target "tr", translation off
- WHEN the TTS language is resolved
- THEN it is "en"

### Requirement: No translation work in passthrough

When translation is off, the system MUST NOT invoke any translation engine (game packs, online, AI, fast/standard translate, sentence layer), MUST NOT download, prepare, or load translation models or AI, and MUST NOT treat the missing translation model as blocking.

#### Scenario: Model missing
- GIVEN translation is off and the translation model is not downloaded
- WHEN a subtitle is recognized
- THEN the pipeline runs and the subtitle is processed

#### Scenario: No engines
- GIVEN translation is off
- WHEN a line is committed
- THEN no engine is invoked and no model download or AI load is started

### Requirement: Text cleaning

In passthrough the committed source text SHALL be cleaned with the same speaker-split and sentence-case processing used for source text in the translation pipeline.

#### Scenario: Cleaned output
- GIVEN translation is off
- WHEN a raw line with speaker markers or irregular casing is committed
- THEN the presented text is the cleaned source text

### Requirement: Display and TV output

The on-screen subtitle SHALL show the cleaned text once (not duplicated as original and translated). The TV SHALL receive the original (source) text. The line MUST carry a distinct origin value (e.g. `ORIGINAL`) so the panel does not render a translation badge or a second copy.

#### Scenario: On-screen
- GIVEN translation is off
- WHEN a line is presented
- THEN the text appears once on screen

#### Scenario: TV
- GIVEN translation is off and TV is connected
- WHEN a line is presented
- THEN the TV receives the original text

### Requirement: Speech in passthrough

When speak is on and translation is off, the spoken text SHALL be the cleaned source text, spoken in the source language, with the queue/flush rules of `read-aloud-controls` applying unchanged.

#### Scenario: Speaking source
- GIVEN speak on, translation off, source "en"
- WHEN a line is presented
- THEN it is spoken using the "en" locale

### Requirement: Controls visibility in passthrough

When translation is off, the target-language controls and the translation-quality group MUST be hidden. The translate toggle itself SHALL remain visible. They MUST reappear when translation is turned on.

#### Scenario: Toggle off
- GIVEN the settings sheet with translation on
- WHEN the user turns translation off
- THEN target-language controls and the quality group are hidden

#### Scenario: Toggle on
- GIVEN translation is off
- WHEN the user turns translation on
- THEN those controls are shown again

### Requirement: Voice-missing hint

The voice-missing hint SHALL use the label of the effective TTS language (source label when translation is off, target label when on).

#### Scenario: Passthrough hint
- GIVEN translation off, source "English", target "Turkish", voice missing
- WHEN the hint is shown
- THEN it names "English"

### Requirement: Toggle transitions

On any translation toggle the system SHALL cancel in-flight translate/AI jobs, reset the stabilizer, clear AI context, and clear the speech queue (per `read-aloud-controls`). When translation is turned back on, the translator MUST be re-prepared and AI re-enabled per current settings; the pipeline MUST wait for model readiness again.

#### Scenario: Off then on
- GIVEN translation was turned off mid-session with jobs running
- WHEN translation is turned on
- THEN stale jobs were cancelled, AI context is empty, and the translator is prepared again

#### Scenario: On then off
- GIVEN translation on with translate jobs in flight
- WHEN translation is turned off
- THEN those jobs are cancelled and their results are not presented

### Requirement: Same-language validation

When translation is off, source == target MUST NOT be treated as an error for the purposes of the pipeline. Existing same-language prevention in the translation-on UI SHALL be unchanged.

#### Scenario: Equal languages stored
- GIVEN stored source equals target and translation off
- WHEN the pipeline runs
- THEN no error is raised and source text is read aloud

### Requirement: Localization

New strings (translate toggle, related hints) SHALL exist in both `values` and `values-tr`.

#### Scenario: Both locales
- GIVEN the new translate-toggle strings
- WHEN resources are checked
- THEN each key exists in both locale files
