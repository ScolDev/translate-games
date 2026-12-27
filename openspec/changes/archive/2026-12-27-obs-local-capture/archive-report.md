# Archive Report: obs-local-capture

**Date**: 2026-12-27
**Artifact store**: openspec
**Verdict carried from verify-report**: PASS WITH WARNINGS (0 CRITICAL, 2 WARNING, 6 SUGGESTION)
**Implementation merged**: PR #2, merge commit `769bb08` on `main` (verified HEAD `7d11ff3`)

## Gate checks

| Check | Result |
|---|---|
| Tasks checkboxes | 25/25 `[x]` in `tasks.md`; no unchecked implementation tasks. No stale-checkbox reconciliation was needed |
| CRITICAL issues in verify-report | None |
| Verify verdict | PASS WITH WARNINGS |

## Delta specs merged into main specs

`openspec/specs/` did not exist before this archive, so each delta was copied as a full spec (no existing requirements to merge against). All three deltas contain ADDED requirements only; nothing was modified or removed, so the destructive-merge warning in `openspec/config.yaml` did not apply.

| Domain | Action | Details |
|---|---|---|
| obs-connection | Created `openspec/specs/obs-connection/spec.md` | 6 requirements added (Discovery, Manual entry, Handshake and authentication, Password protection, Connection states and reconnect, Localization) |
| obs-frame-capture | Created `openspec/specs/obs-frame-capture/spec.md` | 7 requirements added (Active program scene, Screenshot request and pacing, Suspension, Preview and crop, Required-reads cap, Black frame) |
| frame-source-selection | Created `openspec/specs/frame-source-selection/spec.md` | 4 requirements added (Third home card, Routing and source identity, Separate OBS region, Existing sources unchanged) |

Note: the copied files keep the delta headings (`# Delta Spec: ...` and `## ADDED Requirements`). Future deltas against these domains will append or match requirements by name; the headings can be normalized to `# <domain> Specification` / `## Requirements` in a later cleanup.

## Archive location

Target: `openspec/changes/archive/2026-12-27-obs-local-capture/`

This report sits inside the change folder so that one directory move carries every artifact (exploration.md, proposal.md, specs/, design.md, tasks.md, apply-progress.md, verify-report.md, archive-report.md).

## Artifacts archived

| Artifact | Status |
|---|---|
| exploration.md | Present |
| proposal.md | Present |
| specs/ (obs-connection, obs-frame-capture, frame-source-selection) | Present |
| design.md | Present |
| tasks.md | Present, 25/25 complete |
| apply-progress.md | Present |
| verify-report.md | Present |

No artifacts are missing. Engram observation IDs do not apply: this change ran in openspec mode and no `sdd/obs-local-capture/*` observations were read.

## Warnings carried forward (from verify-report)

- 21 of 30 scenarios are covered only by partial or manual evidence. Device test by the user on 2026-12-27 passed.
- The two post-apply fixes (`fe1ee48`, `7d11ff3`) have no regression test.
- Suggestions 1-6 in verify-report.md remain open (black-frame message shown twice in split layout; stale notes in apply-progress.md; black-frame hint wording mismatch; paused state carried across source switch; unmeasured 1 s latency criterion; `ObsClient` comment about password retention).

## Out of scope

`openspec/changes/tts-reading-controls/` was not touched.

## Outstanding actions

- The active folder `openspec/changes/obs-local-capture/` must be moved to `openspec/changes/archive/2026-12-27-obs-local-capture/`. This archive run had no shell or move tool, so the move was not performed.
- Commit the spec merge, the archive move, and the pending `tasks.md` and `verify-report.md` changes (not done here, per instructions).
