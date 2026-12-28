## Exploration: speech-dedup-pause-button

### User Request
1. Stop TTS from repeating the same subtitle: discard a text that is similar (percentage, not equals: >= 90%) to one of the last 2 enqueued texts, only above a minimum length.
2. A round Material button overlapping the middle between the preview and the subtitle panel, to pause/resume detection and read-aloud (e.g. in game menus).

### Current State

#### Speech path
`SubtitleStabilizer` commit (analysis thread) → `MainViewModel.onCommit` (main) → translation (pack / online / AI / ML Kit, or passthrough) → `present()` → `speaker.speak(translated)` → `SpeechQueuePolicy.next`.

- `SpeechQueuePolicy` receives the **translated** text (source text only in passthrough).
- Flush mode (the default, `queueSpeech = false`) has **no dedup at all**: every `present()` cuts and restarts speech.
- Queue mode compares only against the last enqueued text: case-insensitive equals, or prefix extension (speaks the suffix).
- The policy is reset by `speaker.stop()`: pause, source change, language/translation change, speak or queue off, clear history. Not by stabilizer `Cleared`.
- `core/TextSimilarity.ratio` (case-insensitive normalized Levenshtein, 400-char cap) already exists.

#### Why repeats happen (from code reading; not reproduced on a device)
1. **Forget-and-recommit.** 5 empty reads reset the stabilizer's committed text, so a flickering OCR or a brief miss recommits the same line, possibly with one character different. `stabilizer.reset()` (ROI or settings change) does the same.
2. **Alternation A, B, A.** Two texts alternating (HUD text, two lines, partial reads) each differ by more than 20% from the previous commit, so both pass; the one-entry policy misses the repeat.
3. **Translation variance.** The AI engine gets the previous lines as context, so the same source can translate differently each time. Comparing translated text can miss these.
4. **Flush mode**, any of the above restarts speech.

The stabilizer already suppresses commits >= 80% similar to the previous one, so the new filter mainly helps in cases 1-3. Very unstable OCR (reads below 90% similar to each other) will still be spoken again.

#### Pause today (`togglePause`)
- Sets a volatile `paused` flag that gates camera, Remote Play and OBS frame analysis.
- Pause: `speaker.stop()` (stops speech, drops queue, resets policy). Resume: `stabilizer.reset()`, so the line on screen is read again.
- OBS polling is gated (`PollGate`), so the OBS preview freezes; camera preview stays live.
- State lives in the ViewModel: survives configuration changes, not process death; it is also not reset on source change.
- **Gap:** `translateJob`/`aiJob` are not cancelled, and an OCR pass already running can still commit. Either can reach `present()` after pausing and be spoken.
- UI today: `TopBar` icon button, `FocusLayout` icon button, `PausedBadge` on the picture.

#### Layout
`TranslatorLayout` (camera, Remote Play, OBS) is a `Row`: left column `weight(0.46f)`, `SubtitlePanel` `weight(0.54f)`, 20 dp gap and padding. The activity is `sensorLandscape`, so there is no portrait layout. Focus mode is a separate layout with its own pause button.

### Affected Areas
- `core/SpeechQueuePolicy.kt` — 2-entry window, fuzzy check, flush-mode rule.
- `tts/Speaker.kt` — pass the source text as the comparison key.
- `ui/MainViewModel.kt` — pass `text` to `speak`; cancel jobs and guard `present`/`onCommit` while paused.
- `ui/MainScreen.kt` — FAB in the split layout.
- `app/src/test/java/com/ozkan/altyazi/core/SpeechQueuePolicyTest.kt` — new cases; the "flush always returns the full text, even when repeated" test changes.
- `openspec/specs/` `read-aloud-controls` — "Flush mode unchanged" and "Typewriter dedup in queue mode" become MODIFIED (spec currently in `changes/tts-reading-controls/specs/`).
- Strings: none needed (`action_pause`/`action_resume` exist in en and tr).

### Approaches — duplicate filter
1. **Fuzzy window on translated text** — Pros: smallest change. Cons: misses AI translation variance. Effort: Low.
2. **Fuzzy window keyed on source text** (speak the translation, compare the OCR source) — Pros: independent of translation engine; translation usually amplifies OCR jitter. Cons: `next` needs a second parameter. Effort: Low.
3. **Filter before translation in `onCommit`** — Pros: saves translation work, also dedups panel and TV. Cons: changes history and TV behavior; drops lines even when speech is off; harder to test. Effort: Medium.

Recommended: approach 2, with these rules inside the pure policy:
- Window = the last 2 texts actually spoken. A dropped duplicate does not enter it.
- Order matters: check the **typewriter extension first** (adding a word to a long line is >= 90% similar and would otherwise be lost). An extension replaces the newest entry instead of adding one.
- Then: length >= 12 and ratio >= 0.90 against either entry → drop.
- Below 12 characters keep today's behavior (exact match against the last entry only), so "Yes." / "No." / "Yes." is not swallowed.
- Never treat texts as duplicates when their digits differ.
- Apply in flush mode too (a duplicate must not cut and restart speech).

### False drops to accept or mitigate
| Case | Similarity | Mitigation |
|---|---|---|
| "You need 100 gold to buy this" / "You need 500 gold to buy this" | ~97% | digit guard |
| "I can help you" / "I can't help you" | ~94% | none cheap; accept |
| Game really repeats a line with at most one other line in between | 100% | accept; optional time window |
| Short distinct lines | high | minimum length |

The window has no expiry: a repeat is dropped however long ago it was spoken, until 2 other lines are spoken or the policy resets.

History panel and TV: recommend leaving them unchanged; the request is about speech.

### Approaches — pause button
1. **Gap element inside the Row** — replace `spacedBy(20.dp)` with a 20 dp `Box` between the panes holding a 56 dp FAB via `requiredSize` + `zIndex(1f)`. Pros: stays on the boundary with no measuring or weight math. Cons: relies on intentional overflow. Effort: Low.
2. **Overlay `Box` over the Row with computed offset** (`BoxWithConstraints`, x = padding + (width − gap) × 0.46 + gap/2) — Pros: independent overlay. Cons: duplicates layout constants. Effort: Low-Medium.

Recommended: approach 1, vertically centered on the panes, Material 3 `FloatingActionButton` with `CircleShape`, Pause/PlayArrow icon, existing `contentDescription` strings, 56 dp (above the 48 dp minimum). Visually distinct container color while paused. Reuse `viewModel::togglePause`, and close the in-flight gap above.

Note: the FAB covers about 18 dp of each pane. On short screens it can sit over the picture's right edge and compete with the region-selector drag there; check on device.

### Risks
- Filter too aggressive: meaningful one-character differences are lost.
- Filter not enough if OCR varies more than 10% between recommits; only device testing tells.
- In flush mode, dropping A after B keeps B playing while A is on screen.
- Speaker, ViewModel and Compose changes have no unit-test seam and no local Android SDK; only the policy is TDD-covered, verified in CI.

### Open Questions
1. Should the filter also apply with queue mode off (the default)? Recommended: yes.
2. Skip duplicates only in voice, or also in the on-screen history/TV? Recommended: voice only.
3. Keep the existing top-bar pause button next to the new one? Recommended: keep it; focus mode keeps its own button, no FAB there.

### Ready for Proposal
Yes. Estimated size ~150-250 changed lines, within the 400-line budget.
