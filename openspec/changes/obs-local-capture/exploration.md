# Exploration: obs-local-capture

## User Request

1. A third button on the home screen: a mode similar to "share play" that reads the game picture from OBS Studio on the gaming PC over the local network.
2. No external providers (no Twitch or YouTube).
3. Use OBS's WebSocket server to send frames, so the existing subtitle region, OCR, translation and TTS features work on them.
4. The button asks for the IP of the OBS machine; auto-detect it if possible.
5. Do not take GPU performance away from the game. Image only, no audio.
6. Recommend the best alternative.

Assumption: "share play" means the existing **PS5 Remote Play** card. The home screen has only two cards (Remote Play and Camera) and there is no other "Share Play" code.

## Current State

### Home screen and source selection
- `ui/SourcePicker.kt`: two `SourceCard`s in one `Row` (Remote Play, Camera), each calling `onSelect(FrameSource)`.
- `data/AppSettings.kt`: `enum class FrameSource { CAMERA, REMOTE_PLAY }`, chosen on every launch (not persisted). `roiFor`/`withRoi` pick `roi` or `streamRoi`.
- `ui/MainScreen.kt`: `when (state.source)` routes to `SourcePicker`, `CameraPermissionGate` or `RemotePlayScreen` (which switches to `TranslatorLayout` once streaming). `TranslatorLayout` uses a boolean `remoteMode` to choose `StreamCard` or `CameraCard`.

### Frame pipeline
- Camera: `ImageAnalysis.Analyzer` → `MainViewModel.analyze` → `FrameCropper.crop(image, roi)` → `analyzeCrop`.
- Remote Play: `GlFrameGrabber` → `RemotePlayController.frameSink` → `MainViewModel.onStreamFrame` → `frame.read(roi, w, h)` → `analyzeCrop` on `analysisExecutor`, guarded by `streamBusy`.
- **Seam:** `analyzeCrop(crop: Bitmap, settings)`. It is source-agnostic (OCR, optional high-contrast pass, stabilizer, `onCommit`, translation, `present`, TTS and TV output) and recycles the crop. A new source only has to decode a frame, crop it to the region, scale it with `FrameCropper.ocrSize`, and call it. No pipeline rewrite is needed.
- Preview: `StreamCard` draws a `PreviewFrame(bitmap, seq)` with `RoiSelector` on top. The OBS mode can reuse this composable shape.

### Subtitle region
`ui/RoiSelector.kt` edits a normalized `Roi` (0..1), persisted in `SettingsRepository`. It works unchanged on any 16:9 preview.

### Timing constraints that matter here
- `MIN_FRAME_INTERVAL_MS = 120` (about 8 reads per second).
- `Quality.requiredReads` defaults to 4 (`BEST`), and `SubtitleStabilizer.emptyFramesToClear = 5`. Both count frames, so at a low polling rate they turn into seconds: 4 reads at 2 fps is about 2 s before a line appears.

### Network, storage, dependencies
- Manifest already has `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` and `android:usesCleartextTraffic="true"`. No manifest or network security change is needed for `ws://`.
- `targetSdk = 35`: no local network runtime permission today. Targeting SDK 37 or higher will require `ACCESS_LOCAL_NETWORK` ([Android docs](https://developer.android.com/privacy-and-security/local-network-permission)).
- No OkHttp or other WebSocket client is declared; existing HTTP code uses `HttpURLConnection`. JSON uses `org.json` (the real implementation is already a test dependency).
- `tv/TvLink.kt` has a private `localAddress()` that returns the tablet's LAN IPv4 (reusable for a subnet scan).
- Secrets (online API keys) are stored in app-private DataStore; `allowBackup="false"`.

## Protocol Facts (verified)

Sources: [protocol.md](https://github.com/obsproject/obs-websocket/blob/master/docs/generated/protocol.md), `RequestHandler_Sources.cpp`, `WebSocketServer.cpp`, `ConnectInfo.cpp` in `obsproject/obs-websocket`.

- Flow: server sends `Hello` (op 0, with optional `challenge`/`salt`), client sends `Identify` (op 1), server answers `Identified` (op 2). Requests are op 6, responses op 7.
- Auth: `secret = base64(sha256(password + salt))`, `auth = base64(sha256(secret + challenge))`. A wrong password closes the socket with `AuthenticationFailed`.
- Default port 4455; the password is auto-generated and authentication is on by default.
- `eventSubscriptions` defaults to all non-high-volume events; the app should send 0.
- `GetSourceScreenshot`: works with inputs and scenes; `imageFormat`, `imageWidth`/`imageHeight` (8..4096), `imageCompressionQuality` (-1..100). Returns `imageData` as a `data:image/...;base64,` string. There is **no crop parameter**.
- The documentation says width and height are "scale to inner", but the current source uses both values as given. Send only `imageWidth` so the aspect ratio is preserved.
- Implementation: under the OBS graphics lock it renders the source to a texture at the requested size and reads it back; JPEG/PNG encoding then runs on the CPU in a request thread pool. No video encoder is involved.
- `GetSceneList`, `GetInputList` and `GetSceneList.currentProgramSceneName` allow a source picker.
- OBS's "Show Connect Info" dialog shows a QR code with `obsws://ip:port/password`.
- No mDNS or other discovery advertisement was found (web search and documentation; absence of evidence, not a formal guarantee).

## Affected Areas

- `ui/SourcePicker.kt` — third card (three weighted cards; check fit on small landscape screens).
- `data/AppSettings.kt`, `data/SettingsRepository.kt` — `FrameSource.OBS`, host, port, password, source name, OBS region.
- `ui/MainViewModel.kt` — `selectSource`, OBS frame handler feeding `analyzeCrop`, `resetRoi`, required-reads cap.
- `ui/MainScreen.kt`, `ui/TopBar.kt` — routing, `remoteMode` boolean becomes a three-way choice, source chip and hints.
- New `obs/` package — protocol messages, auth, client/controller, discovery.
- New `ui/obs/ObsScreen.kt` — connect form, scan results, password, source picker, errors.
- `app/build.gradle.kts` — OkHttp dependency.
- `res/values/strings.xml`, `res/values-tr/strings.xml` — both required.
- `app/src/test/java/com/ozkan/altyazi/obs/` — unit tests.

## Approaches: Transport

All cost, latency and bandwidth figures below are engineering estimates, not measurements.

| Approach | Gaming PC cost | Latency | Bandwidth | Android side | Effort |
|----------|----------------|---------|-----------|--------------|--------|
| **A. `GetSourceScreenshot` polling** (JPEG, downscaled) | One extra render and readback per request; JPEG on CPU; no video encoder | Poll interval plus about 50-150 ms | About 2-6 Mbps at 3-4 fps | WebSocket client + `BitmapFactory` | Medium |
| B. Local stream (SRT/RTMP/RTSP, record-to-network, or NDI) | Continuous encoder: x264 (CPU) or NVENC (dedicated block, small but not zero); may need a local server or plugin | 0.2-2 s | 3-15 Mbps | Media player or native decoder, frame grabbing | High |
| C. Virtual camera | Local device only; it does not reach the network without extra software on the PC | n/a | n/a | n/a | Not viable alone |
| D. `SaveSourceScreenshot` | Same render cost plus disk writes; the file stays on the PC, so it needs a shared folder | Higher | n/a | SMB or HTTP client | Not viable |
| E. MJPEG or other third-party plugin | Continuous encode; user installs a plugin | Low to medium | 10+ Mbps | MJPEG parser | Medium, adds a PC dependency |

**A. Pros:** built into OBS 28+, nothing to install, pull-based (the tablet sets the rate, so there is no backlog), stops costing anything when paused, fits the existing frame-by-frame pipeline, pure protocol logic is testable.
**A. Cons:** base64 adds about 33% overhead; not suitable for smooth video (the preview updates a few times per second); each request holds the OBS graphics lock while it renders and reads back.

**B. Pros:** smooth preview, high frame rate. **B. Cons:** permanent encoding on the gaming PC, more setup, large Android dependency, and subtitles do not need 30 fps.

## Recommendation: Approach A

Poll `GetSourceScreenshot` over obs-websocket v5.

- **About the GPU requirement:** "zero GPU" is not achievable literally. OBS already uses the GPU to capture and compose the scene. A screenshot adds one small render and readback a few times per second and no encoder session, which is the lowest cost of the viable options. The real impact should be verified on the user's PC with OBS's stats window and an in-game FPS counter.
- **Request:** `imageFormat = "jpg"`, `imageWidth = 1280` (option for 1920), quality about 75-85.
- **Pacing:** self-paced loop with one request in flight; next request when the previous frame has been processed, with a floor of about 250-300 ms (3-4 fps). Skip requests while paused or in the background.
- **Stabilizer:** cap `requiredReads` to 2 in OBS mode (digital frames are stable), otherwise the default quality adds more than 1 s of delay.
- **Crop:** client-side, using the existing region box. The protocol cannot crop, the full frame is needed for the preview anyway, and no OBS scene changes are required.
- **Source:** default to the current program scene; let the user pick a scene or input and remember it.
- **Client:** OkHttp `WebSocket` (small, mature, handles ping and close codes, R8 rules included; verify the version at design time). A hand-written client over `Socket` would avoid the dependency but is not worth the framing bugs.
- **Decoding:** strip the data URI prefix, `java.util.Base64` (works in JVM unit tests, unlike `android.util.Base64`), `BitmapFactory.decodeByteArray`. A 720p JPEG should decode in roughly 10-20 ms, well inside the frame budget.
- **Structure:** an `ObsController` shaped like `RemotePlayController` (state flow, preview flow, `frameSink`). Do not introduce a generic `FrameSource` interface now: three sources with different lifecycles and frame types share only `analyzeCrop`, which already is the seam.

Effort: **Medium**, roughly 700-1000 changed lines including tests and strings.

## Auto-Detect Recommendation

mDNS is not an option because obs-websocket does not advertise itself.

1. Try the last successful host first.
2. Otherwise scan the tablet's IPv4 /24 for TCP 4455 (bounded concurrency about 32-64, connect timeout about 300-500 ms; a few seconds in total). No new permission is needed at `targetSdk 35`.
3. Confirm each open port by reading the obs-websocket `Hello` message (no password needed), so unrelated services are discarded.
4. Always keep manual IP and port entry: VPNs, guest Wi-Fi, client isolation, other subnets, a changed port or a firewall defeat the scan.

Optional later: scan the "Show Connect Info" QR code, which fills IP, port and password in one step but adds a barcode library and camera flow.

## Strict TDD: Pure Logic to Test First

- Auth string computation (known vector built from the protocol example).
- `Identify`/request serialization and `Hello`/response parsing, including error statuses.
- Data URI and base64 extraction.
- Subnet host enumeration from address and prefix length.
- Host/port input parsing and validation.
- Poll pacing and reconnect backoff with an injected clock.
- Required-reads cap and OBS region selection in `AppSettings`.

Sockets, `Bitmap` decoding and UI are not unit-testable in this setup (no local Android SDK; CI is the only compiler). Keep them thin.

## Open Questions for the User

1. Do you play and run OBS on the same PC, and is the game already a source or scene in OBS? (Decides the default source.)
2. Is the delay of roughly 0.5-1 s between an on-screen subtitle and its translation acceptable, with a preview that refreshes only a few times per second?
3. Should the app remember the OBS password (stored in app-private storage, as API keys are)?
4. Is manual entry plus network scan enough for the first version, leaving QR pairing out?

## Risks

- FPS impact is estimated, not measured; a GPU already at 100% can make the readback wait longer on the OBS graphics thread and cause OBS rendering lag. Mitigation: lower rate and resolution; recommend OBS's usual GPU priority setup.
- A source that is not active in OBS may return a black image (game capture hooks only while shown). Mitigation: default to the program scene and detect all-black frames.
- Some exclusive-fullscreen or anti-cheat games are not captured by OBS at all; outside the app's control.
- Windows Firewall or a "public" network profile can block port 4455.
- `ws://` is unencrypted: screenshots travel in clear text on the LAN, and the challenge-response can be attacked offline if the password is weak. The server also grants full OBS control to any authenticated client.
- Password at rest is not encrypted; it must never appear in logs, crash reports or `AppSettings.toString`.
- OBS closed, restarted, source renamed or deleted: needs clear errors and reconnect with backoff.
- Wi-Fi only; mobile data or isolated guest networks will not work. Continuous polling and OCR cost tablet battery.
- Future `targetSdk 37` requires the `ACCESS_LOCAL_NETWORK` runtime permission (also affects Remote Play and TV features).
- A third card may crowd small landscape screens.

## Ready for Proposal

Yes. The open questions refine scope and defaults but do not block the proposal.
