# Design: OBS Local Capture

## Technical Approach

Add a third frame source, modeled on `RemotePlayController`. All decidable logic lives in pure Kotlin under `obs/`, with no `android.*` imports, and is written test-first: protocol codec, auth, endpoint parsing, data URI, subnet, pacing and backoff, close-code policy, black-frame check, secret format. Thin adapters wrap OkHttp (`ObsClient`), sockets (`ObsDiscovery`), Keystore (`ObsPasswordCipher`) and DataStore (`ObsStore`). `ObsController` owns the state machine and the poll loop. `MainViewModel` stays the only place that orchestrates the pipeline. OBS frames enter through the existing `analyzeCrop` seam.

## Architecture Decisions

| Topic | Options | Tradeoff | Decision |
|---|---|---|---|
| WebSocket client | OkHttp / hand-written over `Socket` | Hand-written framing, ping and close handling invites bugs | `com.squareup.okhttp3:okhttp:4.12.0`: stable 4.x line, minSdk 21, ships R8 rules. Version not checked with Context7 (unavailable); confirm in CI |
| Client testability | Android-bound / pure JVM | MockWebServer runs in JUnit only if the client has no Android types | `ObsClient` is pure JVM (OkHttp + `org.json`); integration-tested with `mockwebserver:4.12.0` |
| Where OBS connection data lives | `AppSettings` / own store | `AppSettings` goes everywhere (UI, TV, logs) | `ObsStore` (DataStore `"obs"`: host, port, encrypted password), same as `ConsoleStore` |
| OBS region | Reuse `streamRoi` / own field | User decision: separate | `AppSettings.obsRoi` (keys `obs_roi_*`, default `Roi.STREAM_DEFAULT`); `roiFor`/`withRoi` become a three-way `when`; new `Roi.defaultFor(source)` |
| Password at rest | Plain DataStore / Keystore AES-GCM | Key is lost on reinstall or OS reset | Keystore AES-256-GCM, alias `obs_password`. Stored as `v1:<b64 iv>:<b64 ct>` (pure `ObsSecretFormat`). If decryption fails, the stored value is cleared and the app asks again |
| Scene | Picker / active program scene | User decision | `GetCurrentProgramScene` after `Identified`, then `CurrentProgramSceneChanged` (`eventSubscriptions = 4`, Scenes). Reads `sceneName`, falls back to `currentProgramSceneName`; the event carries `sceneName`. Uses `sourceName`, not UUID, so OBS 28 (v5.0) works |
| Pacing | Push stream / sequential pull | Pull means no backlog and zero cost while stopped | One coroutine loop, one request in flight, minimum 280 ms between request starts (about 3.5 fps), 3 s request timeout |
| Background and pause | Disconnect / stop polling | A reconnect costs a handshake | Keep the socket open and stop polling. Gate: `source == OBS && !paused && foreground`. `MainActivity.onStart`/`onStop` calls `viewModel.setForeground()`; no new lifecycle dependency |
| Reconnect | Unlimited / capped | Battery vs. hands-free recovery | Only after an `Identified` session drops (never after close 4011, the user kicked the client): backoff 1, 2, 4, 8, 15 s (cap), unlimited while in the foreground; Cancel goes to Idle. Auth failure never retries |
| Close-code mapping | Inline / pure policy | Must be testable | `ObsConnectionPolicy.onClosed(code, identified, usedPassword)`: 4009 → `NeedsPassword(incorrect = usedPassword)`; 4010 → `Failed(UnsupportedVersion)`; 4011 (SessionInvalidated, kicked) → `Failed(Kicked)`, never reconnected; after Identified → `Reconnect`; otherwise `Failed(Unreachable)` |
| Discovery | mDNS / /24 scan | OBS does not advertise | Last host (Hello check, 1.5 s); then a TCP scan of the /24 on the port (48 concurrent, 400 ms timeout); then Hello confirmation. One result connects automatically, several are listed, none gives `NotFound`. Manual entry always available |
| Black frame | Ignore / detect | Hidden game capture returns black | Pure `BlackFrameDetector` on 32×18 ARGB samples (luma ≤ 16 on ≥ 98% of samples). After 3 consecutive black frames, `blackFrame = true` shows a hint only; OCR still runs on every frame, because subtitles on a black cutscene are a small share of pixels and read as "black" in the 32×18 sample |
| Required reads | Global setting / cap | 4 reads at 3.5 fps is more than 1 s | `AppSettings.requiredReadsFor(source)` = `min(quality.requiredReads, OBS_MAX_REQUIRED_READS = 2)` for OBS, combined with the existing AI cap |
| Source abstraction | Generic interface / parallel controller | Lifecycles and frame types differ | No interface. `ObsController` sits next to `RemotePlayController`; `PreviewFrame` is reused |

## Sequences

```
connect(endpoint, password?)
 App ──ws://host:port (subprotocol obswebsocket.json)──> OBS
 OBS ──op0 Hello{rpcVersion, authentication?{challenge,salt}}──> App
   auth required && no password  -> NeedsPassword(false), close
 App ──op1 Identify{rpcVersion:1, authentication?, eventSubscriptions:4}──> OBS
 OBS ──op2 Identified | close 4009/4010/4011──> App  -> ObsConnectionPolicy
 App ──op6 GetCurrentProgramScene──> op7 -> scene; save endpoint (+password if used)
 state = Streaming(endpoint, scene)

poll loop (Dispatchers.IO, while connected)
 await gate; t0 = now
 op6 GetSourceScreenshot{sourceName:scene, imageFormat:"jpg", imageWidth:1280, imageCompressionQuality:80}
 op7 ok -> ObsDataUri.decode -> BitmapFactory.decodeByteArray
        -> black check -> preview.value = PreviewFrame(bitmap, seq++) -> frameSink(bitmap)
 op7 error (e.g. 600 not found) -> re-query GetCurrentProgramScene
 timeout / socket closed -> policy -> Reconnecting(attempt) with ReconnectBackoff
 delay(PollPacer.nextDelay(t0, now))
op5 Event CurrentProgramSceneChanged{sceneName} -> scene = sceneName (next poll uses it)
```

## Data Flow

```
ObsController.frameSink(full: Bitmap)  [IO thread, full bitmap owned by controller/preview]
 -> MainViewModel.onObsFrame: guard source==OBS, !paused, modelReady, streamBusy CAS
 -> FrameCropper.crop(full, settings.obsRoi)   // new Bitmap overload, never returns `full`
 -> analysisExecutor { analyzeCrop(crop, s) }  // unchanged: OCR, stabilizer, translate, TTS, TV
```

Gotcha: `Bitmap.createBitmap` may return its source when the region covers the whole frame. The overload copies in that case because `analyzeCrop` recycles its input. Preview bitmaps are never recycled by hand (about 3 per second, left to GC).

## File Changes

Paths are under `app/src/main/java/com/ozkan/altyazi/` (tests under `app/src/test/...`).

| File | Action | Notes |
|---|---|---|
| `obs/ObsProtocol.kt` | Create | OpCodes, close codes, `ObsMessage` (Hello, Identified, Event, Response), `identify()`, `request()`, `parse()` |
| `obs/ObsAuth.kt` | Create | `compute(password, salt, challenge)`: SHA-256 and `java.util.Base64` |
| `obs/ObsEndpoint.kt` | Create | `parse(host, port)` (accepts `ip:port`, port 1..65535, default 4455); `toString` has no secrets |
| `obs/ObsDataUri.kt`, `obs/ObsSubnet.kt` | Create | Base64 payload extraction; /24 hosts without network, broadcast or own address |
| `obs/ObsTiming.kt` | Create | `PollPacer`, `ReconnectBackoff` (time passed in as an argument) |
| `obs/ObsConnectionPolicy.kt`, `obs/BlackFrameDetector.kt`, `obs/ObsSecretFormat.kt` | Create | Pure policies |
| `obs/ObsClient.kt` | Create | OkHttp session: `connect`, `request(type, data, timeoutMs)` with `requestId` → `CompletableDeferred`, `events` flow, `closed`, ping every 10 s |
| `obs/ObsDiscovery.kt` | Create | Local IPv4 (copied from `TvLink.localAddress`), TCP probe, Hello probe |
| `obs/ObsStore.kt`, `obs/ObsPasswordCipher.kt` | Create | DataStore and Keystore adapters |
| `obs/ObsController.kt` | Create | `ObsUiState`/`ObsConnection`/`ObsError`, discovery, connect, poll loop, preview, `frameSink`, `setPolling` |
| `ui/obs/ObsScreen.kt` | Create | Scan status and results, manual host/port, password dialog, errors, firewall hint |
| `data/AppSettings.kt`, `data/SettingsRepository.kt` | Modify | `FrameSource.OBS`, `obsRoi`, `Roi.defaultFor`, `requiredReadsFor`, keys |
| `core/RoiMapping.kt`, `camera/FrameCropper.kt` | Modify | Pure `pixelRect(roi, w, h)`; `crop(Bitmap, Roi)` overload |
| `ui/MainViewModel.kt` | Modify | `obs`, `onObsFrame`, gate, `setForeground`, reads cap, `resetRoi`, `onCleared` |
| `ui/MainScreen.kt`, `ui/SourcePicker.kt`, `ui/TopBar.kt`, `MainActivity.kt` | Modify | OBS route, `PictureKind` replaces `remoteMode`, `StreamCard(preview, roi)`, third card, chip icon and label params, foreground callback |
| `app/build.gradle.kts` | Modify | okhttp, test mockwebserver |
| `res/values/strings.xml`, `res/values-tr/strings.xml` | Modify | en + tr |

Estimate: about 1,300 production and 700 test lines. That is above the proposal's 700-1,000 and is covered by `size:exception`.

## Testing Strategy

| Layer | What | Approach |
|---|---|---|
| Unit (TDD first) | Auth fixed vector; Identify/request JSON; Hello/Response/Event parsing including failures and missing fields; data URI; endpoint parsing; /24 enumeration; pacer and backoff; close-code policy; black-frame threshold and counter; secret format round-trip and garbage input; `pixelRect`; `AppSettings` OBS region, `defaultFor`, `requiredReadsFor` | JUnit4, real `org.json`. Auth vector computed outside the app during apply |
| Integration | `ObsClient` handshake with and without auth, 4009 close, request correlation, event delivery | MockWebServer `withWebSocketUpgrade` |
| Manual (CI APK) | Scan, manual entry, password, scene switch, OBS restart, background and pause stop polling, black-frame hint, Remote Play and Camera unchanged, three cards on a small screen | Checklist |

## Migration / Rollout

No migration. New keys default (`obs_roi_*` falls back to `STREAM_DEFAULT`); the separate `"obs"` store is new; `FrameSource` is not persisted. Rollback: revert the PR. Old builds ignore the new keys, and the Keystore alias is harmless.

## Open Questions

- [ ] Align with the specs on unlimited reconnects and automatic connection to a single scan result.
- [ ] Accepted limitation: a non-16:9 OBS canvas is stretched in the 16:9 preview. The region stays correct because it is normalized.
- [ ] Confirm the OkHttp version and close codes 4009/4010 against official sources during apply (Context7 was unavailable).
