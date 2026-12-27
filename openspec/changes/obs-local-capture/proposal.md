# Proposal: OBS Local Capture

## Intent

Players who run the game and OBS Studio on a PC have no way to feed that picture into the app without a camera or PS5 Remote Play. This change adds a third source that pulls frames from OBS over the local network. It uses no external providers, no audio, and no video encoder on the gaming PC. Subtitle region, OCR, translation and TTS keep working unchanged.

## Scope

### In Scope
- Third home card **"OBS (local network)"** next to Remote Play and Camera.
- Connect screen with these steps: try the last-used host, then scan the tablet's /24 on port 4455 (only hosts that answer with an obs-websocket `Hello` count), with manual IP/port entry always available (default 4455).
- Optional OBS WebSocket password, stored encrypted on the device and never logged.
- obs-websocket v5 client: `Hello`/`Identify` with challenge auth, `eventSubscriptions` limited to scene events.
- Always capture the **active program scene**: `GetCurrentProgramScene`, follow `CurrentProgramSceneChanged`. No scene or source picker.
- `GetSourceScreenshot` polling: JPEG, width about 1280, 3-4 fps, one request in flight, paused in the background or while the app is paused.
- Preview with the existing region box; crop on the device; frames go into `MainViewModel.analyzeCrop`.
- Required consecutive reads capped at 2 in OBS mode.
- Clear errors for: OBS not found, wrong password, connection lost (reconnects with backoff), all-black frame.
- en + tr strings.

### Out of Scope
- QR pairing, video streaming (SRT/RTMP/NDI), audio, TLS/`wss://`, choosing a scene or source, remote access outside the LAN, `ACCESS_LOCAL_NETWORK` (targetSdk stays 35).

## Capabilities

### New Capabilities
- `obs-connection`: discovery (last host, subnet scan, Hello check), manual entry and validation, auth, encrypted password storage, connection states, reconnect.
- `obs-frame-capture`: following the active scene, screenshot request parameters, pacing, decoding, preview, region crop into the pipeline, required-reads cap, black-frame handling.
- `frame-source-selection`: third home card, routing, how the OBS region is kept separate from the other sources.

### Modified Capabilities
- None (`openspec/specs/` is empty).

## Approach

Approach A from the exploration:
- New `obs/` package with pure protocol code (messages, auth, data URI decoding, subnet enumeration, pacing and backoff) written test-first.
- Thin OkHttp WebSocket transport.
- `ObsController` modeled on `RemotePlayController`, with no generic source interface.
- Password encrypted with an Android Keystore AES-GCM key.

## Affected Areas

| Area | Impact | Description |
|------|--------|-------------|
| `app/src/main/java/com/ozkan/altyazi/obs/` | New | Protocol, client, controller, discovery |
| `app/src/main/java/com/ozkan/altyazi/ui/obs/ObsScreen.kt` | New | Connect UI |
| `ui/SourcePicker.kt`, `ui/MainScreen.kt`, `ui/TopBar.kt` | Modified | Third card, routing, source chip |
| `ui/MainViewModel.kt` | Modified | OBS frame handler, reads cap |
| `data/AppSettings.kt`, `data/SettingsRepository.kt` | Modified | `FrameSource.OBS`, host, port, password, region |
| `app/build.gradle.kts` | Modified | OkHttp |
| `res/values*/strings.xml` | Modified | en + tr |
| `app/src/test/.../obs/` | New | Unit tests |

## Risks

| Risk | Likelihood | Mitigation |
|------|------------|------------|
| FPS impact on a GPU-bound PC (estimated, not measured) | Med | Low rate and resolution, one request in flight; verify with OBS stats |
| Firewall or client isolation blocks port 4455 | Med | Manual entry; hint text |
| Unencrypted `ws://` on the LAN | Low | LAN only; documented |
| Keystore key lost (reinstall or OS reset) | Low | Ask for the password again |
| Third card crowds small screens | Low | Check the layout |

## Rollback Plan

Revert the single PR (`size:exception`). The old build ignores the new DataStore keys, `FrameSource` is not persisted, and the existing sources are unchanged.

## Dependencies

- OkHttp, OBS Studio 28+ with WebSocket server enabled.

## Success Criteria

- [ ] The third card connects to OBS by scan or by manual IP, with or without a password.
- [ ] Subtitles in the active scene are translated within about 1 s; scene switches are followed.
- [ ] Remote Play and Camera behave as before.
- [ ] `./gradlew testDebugUnitTest` passes; the CI APK works on a device.
