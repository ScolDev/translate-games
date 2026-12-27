# Delta Spec: frame-source-selection

New capability. Select OBS as a third frame source and keep its settings separate.

## ADDED Requirements

### Requirement: Third home card
The home screen SHALL offer "OBS (local network)" next to Remote Play and Camera. All three cards MUST remain usable on small landscape screens. The source choice remains unpersisted.

#### Scenario: Select OBS
- GIVEN the home screen
- WHEN the user selects the OBS card
- THEN the OBS connect screen opens without a camera permission request

### Requirement: Routing and source identity
Once connected, the system SHALL show the translator layout with the OBS preview, and source indicators and hints SHALL identify OBS. Only the selected source SHALL feed the pipeline.

#### Scenario: Leaving OBS
- GIVEN OBS capture is running
- WHEN the user switches to another source
- THEN OBS capture and connection stop and no late OBS frame is processed

### Requirement: Separate OBS region
The system SHALL persist a distinct OBS subtitle region (`obsRoi`), independent of the Camera region and the Remote Play `streamRoi`. Editing or resetting the region MUST affect only the active source's region.

#### Scenario: Independent edit
- GIVEN stored Camera and Remote Play regions
- WHEN the user changes the region in OBS mode
- THEN only `obsRoi` changes

#### Scenario: Restart
- GIVEN a customized `obsRoi`
- WHEN the app restarts and OBS is selected
- THEN that region is restored

#### Scenario: Reset
- GIVEN OBS mode
- WHEN the user resets the region
- THEN `obsRoi` returns to its default and the others are unchanged

#### Scenario: First use
- GIVEN no stored `obsRoi`
- WHEN OBS is first selected
- THEN a default region for a 16:9 picture is used

### Requirement: Existing sources unchanged
Camera and Remote Play behavior and stored settings SHALL remain unchanged.

#### Scenario: Upgrade
- GIVEN stored regions from the previous version
- WHEN the updated app is used with Camera or Remote Play
- THEN they behave as before
