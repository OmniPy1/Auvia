# Auvia migration and permanent installation

**Status: planning + safe documentation.** Owner approval required before any production signing key or package change.

## Current state

- Candidate builds use temporary package `dev.auvia.candidate11` and a disposable one-run signing certificate.
- Non-candidate release path (when `AUVIA_RELEASE_STORE` is set) uses package `dev.auvia` and owner-controlled signing.
- Encrypted text backup currently supports selected chats + notes only (TextBackup v1). Settings, themes, workflows, skills, model manifests, connector metadata and credentials are excluded.

## Recommended one-time migration path (no automatic uninstall)

1. On the existing candidate install: export an encrypted text backup of all important chats and notes (Studio → System → Backups).
2. Install the new stable-signed APK alongside it (different package ID or same ID with matching signature once owner key is used).
3. On the new install: import the backup and verify all conversations and notes appear as new copies.
4. Manually re-create or re-import themes, workflows, skills, model preferences and connector authorizations.
5. After verification, the owner may uninstall the old candidate.

## What must not be automated

- Never automatically uninstall or wipe the previous install.
- Never export raw credentials or API keys by default.
- Permanent package ID and signing key require explicit owner approval and a secure key store outside the repository.

## Next implementation steps (safe, no secrets)

- Expand encrypted backup schema (v2) to optionally include projects, settings summaries, theme files, workflow definitions and model manifests (still no raw secrets).
- Add schema version, integrity checks and migration tests.
- Document versionCode monotonicity and update manifest.
- Add UI warnings when importing from a different package or older candidate.

See also PREVIEW.md installation notes and planning/DELIVERY.md personal priorities.
