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

#### Scenario: Resume
- GIVEN detection is paused with text on screen
- WHEN the user resumes
- THEN that text is detected again and spoken if speak is on
