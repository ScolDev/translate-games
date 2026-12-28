# Adaptive Layout Specification

## Purpose

Portrait and landscape support for all screens, with continuity across rotation.

## Requirements

### Requirement: Unlocked orientation

The app MUST NOT force landscape; it SHALL follow the device orientation.

#### Scenario: Rotate to portrait
- GIVEN auto-rotate is enabled
- WHEN the device is turned upright
- THEN the app displays in portrait

### Requirement: Translator arrangement

When the available area is taller than wide, the translator SHALL show the picture on top, the floating buttons in the middle, and subtitles below. Otherwise picture and subtitles SHALL be side by side.

#### Scenario: Portrait
- GIVEN any source is active
- WHEN the area is taller than wide
- THEN picture, buttons and subtitles are stacked vertically

#### Scenario: Landscape
- GIVEN any source is active
- WHEN the area is wider than tall
- THEN picture and subtitles are side by side with the buttons on their boundary

### Requirement: Controls stay reachable

In both orientations, every control on the home screen, Remote Play screen, OBS screen, translator top bar and fullscreen mode MUST be visible or reachable by scrolling, without being clipped.

#### Scenario: Narrow portrait phone
- GIVEN a narrow portrait screen
- WHEN any of those screens is shown
- THEN all its controls can be reached and tapped

### Requirement: Continuity across rotation

Rotation MUST NOT restart or disconnect the active source, or change the selected source, pause state, fullscreen mode or subtitle history. The region selector SHALL keep covering the same relative area of the picture, and recognition SHALL match the area shown.

#### Scenario: Rotate during a session
- GIVEN camera, Remote Play or OBS is running with a custom region
- WHEN the device is rotated
- THEN the preview continues without reconnecting and the region covers the same picture content

#### Scenario: Adjust region in portrait
- GIVEN the portrait layout
- WHEN the user drags the region selector
- THEN the region follows the drag and recognition uses it
