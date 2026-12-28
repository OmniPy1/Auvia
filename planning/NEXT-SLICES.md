# Next safe implementation slices

All items below can be done without permanent signing keys, live OAuth accounts, or physical device access. They preserve existing behavior.

## Slice 1 — Versioned backup v2 (highest priority)
- Extend TextBackup to support schema version 2.
- Optionally include project briefs, theme JSON files, workflow definitions, and model manifests.
- Still exclude raw credentials and API keys.
- Add round-trip tests and UI checkbox for "include settings & themes".
- Update MIGRATION.md with the new capability.

## Slice 2 — Static Connectors directory
- Add a read-only Studio section that lists known connectors (GitHub already partial, others as "coming").
- Show required scopes and current status.
- Reuse existing GitHubAccounts pattern.
- No network calls or token storage changes.

## Slice 3 — Import warnings
- On backup import, detect and warn if the source appears to come from a different package or older candidate.
- Display the recommended migration steps.

## Slice 4 — Live search scaffolding
- Add data classes for Citation, SearchResult.
- Stub a tool chooser that can later route weather/news/sports.
- Keep existing Open-Meteo path unchanged.

## Slice 5 — Animation & setup notes
- Document the desired initial animated backdrop (logo + fluid motion at device frame rate).
- List every sheet/gesture that needs frame-rate verification on hardware.

These slices close more of the directive without crossing any blockers. After each slice: commit, update FEATURE-MATRIX.md and CHANGELOG.md, keep tests green.
