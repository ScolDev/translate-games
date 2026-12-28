# Detection Pause Specification

## Purpose

On-screen controls to pause and resume text detection and read-aloud, and to open settings.

## Requirements

### Requirement: Floating controls

The split translator layout (camera, Remote Play, OBS) SHALL show two round Material buttons, Pause/Resume and Settings, centered on the boundary between picture and subtitle panel and overlapping it, in both orientations. The Pause/Resume icon and accessibility label MUST reflect the current state, and the paused state MUST be visually distinct. Any new label MUST exist in en and tr.

#### Scenario: Toggle
- GIVEN detection is running
- WHEN the user taps Pause, then Resume
- THEN detection pauses, then resumes, and the icon and label follow each state

#### Scenario: Open settings
- GIVEN the split layout is shown
- WHEN the user taps the floating Settings button
- THEN the settings sheet opens and the pause state is unchanged

### Requirement: Top bar and fullscreen controls

The top bar MUST NOT contain a pause button and SHALL keep its settings button. Fullscreen (focus) mode SHALL keep its own pause button and MUST NOT show the floating buttons.

#### Scenario: Split layout
- GIVEN the split layout is shown
- WHEN the top bar is inspected
- THEN it has a settings button and no pause button

#### Scenario: Fullscreen
- GIVEN the user paused in the split layout
- WHEN fullscreen mode is entered
- THEN it shows its own Resume button and no floating buttons

### Requirement: Pause suppresses all output

While paused, the system MUST stop current speech, drop queued speech, and detect no new text. Work started before the pause MUST NOT add or update a subtitle line, send it to TV, or speak it, even after resuming.

#### Scenario: Translation in flight
- GIVEN a translation (any engine, including AI) is pending
- WHEN the user pauses and it completes
- THEN nothing is shown, sent to TV, or spoken

#### Scenario: Recognition in flight
- GIVEN a frame is being recognized
- WHEN the user pauses before the text is committed
- THEN the text is ignored

### Requirement: Resume does not re-read on-screen text

After resuming, the text on screen at that moment (the first analyzed frame) MUST NOT be read aloud. It SHALL still be shown and added to history. Lines of 12 characters or more match at 80% similarity (how OCR reads are grouped into a line), shorter ones only exactly, and different numbers never match. Muting SHALL end at the first other line or after 5 consecutive blank frames.

#### Scenario: Text on screen at resume
- GIVEN detection is paused with text on screen and speak is on
- WHEN the user resumes
- THEN that text is shown and added to history, and is not spoken

#### Scenario: Next new line
- GIVEN the on-screen text was muted after resuming
- WHEN a different line appears
- THEN it is spoken, and later lines follow the normal speech rules

#### Scenario: Noisy read of the on-screen text
- GIVEN the first frame after resuming read the line with a few wrong characters (at least 80% similar)
- WHEN the line is committed
- THEN it is not spoken

#### Scenario: Missed reads
- GIVEN the on-screen text is being muted
- WHEN fewer than 5 consecutive frames are blank
- THEN it stays muted

#### Scenario: Screen cleared
- GIVEN the on-screen text was muted after resuming
- WHEN 5 consecutive frames are blank and the same text appears again
- THEN it follows the normal speech rules

#### Scenario: Blank at resume
- GIVEN the screen has no subtitle when the user resumes
- WHEN the first line appears
- THEN it is spoken

### Requirement: Pause keeps the spoken-lines memory

Pausing MUST stop current speech and drop queued speech, but MUST NOT clear the memory of spoken lines used for speech deduplication. Source switch, language or translation changes, turning speak or queue off, and clearing history SHALL still clear it.

#### Scenario: Recently spoken line after resuming
- GIVEN a line was spoken before the pause
- WHEN it is committed again after resuming, within the deduplication window
- THEN it is not spoken again
