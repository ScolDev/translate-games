# Delta Spec: obs-frame-capture

New capability. Poll the active program scene and feed the existing subtitle pipeline.

## ADDED Requirements

### Requirement: Active program scene
The system SHALL capture only the active program scene, read on connect and followed through scene-change events. It MUST NOT offer a scene or source picker.

#### Scenario: Scene switch
- GIVEN capture is running on scene A
- WHEN OBS switches the program to scene B
- THEN subsequent requests target B

### Requirement: Screenshot request and pacing
Requests SHALL ask for JPEG with width about 1280, preserving aspect ratio. The rate SHALL NOT exceed 4 per second (target 3-4), with at most one request in flight. A slow response or slow processing MUST lower the rate, not queue requests. A failed or undecodable response MUST NOT stop capture.

#### Scenario: Slow response
- GIVEN a request is unanswered
- WHEN the next interval elapses
- THEN no second request is sent

#### Scenario: Bad frame
- GIVEN a response that is an error or cannot be decoded
- WHEN it arrives
- THEN it is dropped and polling continues

### Requirement: Suspension
No screenshot requests SHALL be sent while the app is paused or in the background. Capture SHALL resume afterwards.

#### Scenario: Pause and resume
- GIVEN capture is running
- WHEN the user pauses, then resumes
- THEN requests stop, then restart

### Requirement: Preview and crop
Each decoded frame SHALL update the preview with the adjustable region box. The device SHALL crop the OBS region from the frame and pass it to the existing OCR, translation and TTS pipeline, whose behavior is unchanged.

#### Scenario: Subtitle in region
- GIVEN a subtitle inside the region of the active scene
- WHEN frames are captured
- THEN it is recognized, translated and spoken per current settings

#### Scenario: Region moved
- GIVEN capture is running
- WHEN the user moves the region box
- THEN later crops use the new region

### Requirement: Required-reads cap
In OBS mode, required consecutive reads MUST be at most 2. Lower values MUST be kept, and other sources MUST be unaffected. The stored setting MUST NOT change.

#### Scenario: Best quality
- GIVEN a setting requiring 4 reads
- WHEN the source is OBS
- THEN 2 reads commit a line

#### Scenario: Back to camera
- GIVEN the same setting after using OBS
- WHEN the source is Camera
- THEN the previous rule applies

### Requirement: Black frame
An all-black frame SHALL trigger a visible message. OCR MUST still run on every frame, so text over a black picture (for example a cutscene) is still read. The message SHALL clear when a non-black frame arrives.

#### Scenario: Capture source inactive
- GIVEN OBS returns an all-black image
- WHEN it is processed
- THEN the black-frame message is shown

#### Scenario: Subtitle over a black cutscene
- GIVEN the frame is almost entirely black
- AND white text is visible inside the OBS region
- WHEN it is processed
- THEN OCR runs on the region and the text is read

#### Scenario: Picture returns
- GIVEN the black-frame message is shown
- WHEN a non-black frame arrives
- THEN the message disappears
