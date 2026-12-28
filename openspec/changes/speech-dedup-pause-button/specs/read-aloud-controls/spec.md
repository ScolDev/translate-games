# Delta for read-aloud-controls

Base text: `openspec/changes/tts-reading-controls/specs/read-aloud-controls/spec.md` (not yet in `openspec/specs/`).

## RENAMED Requirements

### Requirement: Flush mode unchanged → Flush mode interrupts only for new speech

(Reason: flush mode now skips duplicates.)
(Migration: invert the repeated-text flush test.)

### Requirement: Typewriter dedup in queue mode → Speech deduplication

(Reason: applies to both modes.)
(Migration: None.)

## MODIFIED Requirements

### Requirement: Flush mode interrupts only for new speech

When `queueSpeech` is `false`, every line that passes speech deduplication SHALL flush current speech and speak the full text. A dropped line MUST NOT interrupt current speech.
(Previously: every line was spoken with flush; no dedup.)

#### Scenario: Repeated identical text in flush mode
- GIVEN `queueSpeech` is off
- WHEN the same text is presented twice
- THEN it is spoken once and the second does not restart speech

#### Scenario: Extension in flush mode
- GIVEN the newest entry is "Open the door"
- WHEN "Open the door now" is presented
- THEN the full text is spoken with flush

### Requirement: Speech deduplication

In both modes the system SHALL decide what to speak with a pure-Kotlin policy that compares **source** (recognized) text, ignoring case and whitespace differences. It keeps a window of the last 2 spoken lines. Rules, in order:

1. Blank: speak nothing; window unchanged.
2. Extension (source starts with the newest entry's source and is longer): replace the newest entry. If it adds no letter or digit, speak nothing. Otherwise, in queue mode speak only the new suffix from a whole word when the translation also extends the previous translation, else the full translation.
3. Source of 12 or more characters, similarity >= 0.90 to either entry, with identical digits: drop.
4. Source under 12 characters exactly matching the newest entry: drop.
5. Otherwise speak the full translation and add it to the window.

Dropped lines MUST NOT enter the window. Texts with differing digits MUST NOT be duplicates. Deduplication MUST affect voice only, not on-screen history or TV.
(Previously: queue mode only, exact or prefix match against the last enqueued text.)

#### Scenario: Alternating lines
- GIVEN "The door is locked" and then "Find the old key" were spoken
- WHEN "The door is locked" is presented
- THEN nothing is spoken and history still shows it

#### Scenario: Near-duplicate source, different translation
- GIVEN "The door is locked" was spoken
- WHEN source "The door is iocked" is presented with a different translation
- THEN nothing is spoken

#### Scenario: Differing digits
- GIVEN "You need 100 gold" was spoken
- WHEN "You need 500 gold" is presented
- THEN it is spoken

#### Scenario: Extension speaks suffix only
- GIVEN queue mode and the newest entry is "Hello"
- WHEN "Hello there friend" is presented
- THEN only "there friend" is enqueued

#### Scenario: Short lines alternate
- GIVEN "Yes." and then "No." were spoken
- WHEN "Yes." is presented
- THEN it is spoken

#### Scenario: Short exact repeat
- GIVEN "Yes." was just spoken
- WHEN " yes. " is presented
- THEN nothing is spoken

#### Scenario: Line leaves the window
- GIVEN line A was spoken, then two other distinct lines
- WHEN A is presented
- THEN it is spoken

#### Scenario: Blank text
- GIVEN any window
- WHEN whitespace-only text is presented
- THEN nothing is spoken and the window is unchanged

### Requirement: Events that clear the queue

In both modes, the system SHALL stop current speech, drop all queued utterances, and empty the dedup window on each of: pause; source change or unselect; speak turned off; queue mode turned off; target/source language change; translation (passthrough) toggle; `clearHistory`.
(Previously: a single queue-mode dedup state.)

#### Scenario: Clearing event
- GIVEN speech is playing and the window holds "Hello"
- WHEN any listed event occurs
- THEN speech stops, the queue is empty, and the window is empty

#### Scenario: Same text after clearing
- GIVEN a clearing event occurred after "Hello" was spoken
- WHEN "Hello" is presented again
- THEN it is spoken in full
