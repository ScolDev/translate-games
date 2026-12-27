# Delta Spec: read-aloud-controls

New capability. Covers queue vs flush speech, typewriter dedup, queue clearing rules, and speech rate.

## ADDED Requirements

### Requirement: Settings and defaults

The system SHALL expose `queueSpeech` (Boolean, default `false`) and `speechRate` (Float, default `1.1`). Defaults MUST reproduce pre-change behavior (flush mode, 1.1x rate). Both settings MUST persist across restarts.

#### Scenario: Fresh install or existing user
- GIVEN no stored values for the new keys
- WHEN settings are read
- THEN `queueSpeech` is `false` and `speechRate` is `1.1`

### Requirement: Control visibility

The queue-speech toggle and the speech-rate slider SHALL be visible only while `speak` is on.

#### Scenario: Speak off
- GIVEN `speak` is off
- WHEN the settings sheet is shown
- THEN neither the queue toggle nor the rate slider is shown

#### Scenario: Speak on
- GIVEN `speak` is on
- WHEN the settings sheet is shown
- THEN both the queue toggle and the rate slider are shown

### Requirement: Flush mode unchanged

When `queueSpeech` is `false`, every spoken line SHALL flush any current speech and speak the full text. No dedup policy MUST be applied.

#### Scenario: Repeated identical text in flush mode
- GIVEN `queueSpeech` is off
- WHEN the same text is presented twice
- THEN the full text is spoken with flush both times

### Requirement: Queue mode never interrupts

When `queueSpeech` is `true`, the system SHALL append utterances to the speech queue without flushing, with no cap on queue length. Each utterance MUST have a unique utterance id.

#### Scenario: New line while speaking
- GIVEN queue mode is on and an utterance is being spoken
- WHEN a new, different line is presented
- THEN the current utterance is not cut and the new line is enqueued after it

### Requirement: Typewriter dedup in queue mode

In queue mode the system SHALL decide what to enqueue by comparing the new text to the last enqueued text (the dedup state), using a pure-Kotlin policy. Comparison for blank/equality purposes MUST ignore leading/trailing and differing whitespace as stated below.

- Exact duplicate (equal after trim): enqueue nothing.
- Extension (new text starts with the last enqueued text): enqueue only the suffix after that prefix, trimmed; if the trimmed suffix is blank, enqueue nothing.
- Otherwise (shorter, different, or unrelated): enqueue the full text (trimmed) and make it the new dedup state.
- Blank new text: enqueue nothing, dedup state unchanged.
- When something is enqueued, the dedup state SHALL become the new full text, not just the suffix.

#### Scenario: Exact duplicate skipped
- GIVEN the last enqueued text is "Hello there"
- WHEN "Hello there" is presented
- THEN nothing is enqueued

#### Scenario: Extension enqueues suffix only
- GIVEN the last enqueued text is "Hello"
- WHEN "Hello there friend" is presented
- THEN only "there friend" is enqueued and the dedup state becomes "Hello there friend"

#### Scenario: Whitespace-only difference
- GIVEN the last enqueued text is "Hello there"
- WHEN "Hello there " or "Hello there   " is presented
- THEN nothing is enqueued

#### Scenario: Extension with only whitespace added
- GIVEN the last enqueued text is "Hello"
- WHEN "Hello   " is presented
- THEN nothing is enqueued (suffix is blank)

#### Scenario: Shorter line enqueues full text
- GIVEN the last enqueued text is "Hello there friend"
- WHEN "Hello there" is presented
- THEN "Hello there" is enqueued in full and becomes the dedup state

#### Scenario: Different line enqueues full text
- GIVEN the last enqueued text is "Hello there"
- WHEN "Goodbye" is presented
- THEN "Goodbye" is enqueued in full

#### Scenario: First line with empty dedup state
- GIVEN the dedup state is empty
- WHEN "Hello" is presented
- THEN "Hello" is enqueued

#### Scenario: Blank text
- GIVEN any dedup state
- WHEN blank or whitespace-only text is presented
- THEN nothing is enqueued and the dedup state is unchanged

### Requirement: Events that clear the queue

The system SHALL stop current speech, drop all queued utterances, and reset the dedup state (to empty) on each of: pause; source change or unselect; speak turned off; queue mode turned off; target/source language change; translation (passthrough) toggle; `clearHistory`.

#### Scenario: Clearing event
- GIVEN queue mode is on with queued utterances and dedup state "Hello"
- WHEN any listed clearing event occurs
- THEN speech stops, the queue is empty, and the dedup state is empty

#### Scenario: Same text after clearing
- GIVEN a clearing event just occurred after "Hello" was enqueued
- WHEN "Hello" is presented again
- THEN "Hello" is enqueued in full

### Requirement: Events that do not clear the queue

The system MUST NOT clear the queue or reset the dedup state on a stabilizer `Cleared` event or on a speech-rate change.

#### Scenario: Stabilizer cleared
- GIVEN queued utterances and dedup state "Hello"
- WHEN the stabilizer emits `Cleared`
- THEN the queue and dedup state are unchanged

#### Scenario: Rate change
- GIVEN queued utterances and dedup state "Hello"
- WHEN the speech rate changes
- THEN the queue and dedup state are unchanged

### Requirement: Speech rate bounds

The speech rate SHALL range from 0.5 to 2.0 inclusive, in steps of 0.1, default 1.1. On read, a stored value outside the range MUST be clamped to the nearest bound; a corrupt or non-finite stored value MUST fall back to a valid value within range (default 1.1).

#### Scenario: Below range
- GIVEN stored rate 0.1
- WHEN settings are read
- THEN `speechRate` is 0.5

#### Scenario: Above range
- GIVEN stored rate 5.0
- WHEN settings are read
- THEN `speechRate` is 2.0

#### Scenario: Corrupt value
- GIVEN stored rate is NaN
- WHEN settings are read
- THEN `speechRate` is 1.1

#### Scenario: In-range value
- GIVEN stored rate 1.5
- WHEN settings are read
- THEN `speechRate` is 1.5

### Requirement: Rate applied live

A rate change SHALL apply to utterances spoken after the change, without restart and without clearing the queue. The rate MUST also be applied when the TTS engine is created or its language is re-applied.

#### Scenario: Change while speak on
- GIVEN speak is on and rate is 1.1
- WHEN the user sets rate 1.8
- THEN the next spoken utterance uses 1.8

### Requirement: Localization

All new user-facing strings SHALL exist in both `values` (en) and `values-tr` (tr).

#### Scenario: Both locales
- GIVEN the new strings for queue toggle and rate slider
- WHEN resources are checked
- THEN each key exists in both locale files
