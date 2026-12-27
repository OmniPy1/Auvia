# Reliability, sync and disaster recovery

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Recover user work without reviving revoked authority or repeating real-world actions.

## Conflict policy

Use per-object revisions and device counters with a sync cursor per workspace. Append conversation turns by immutable ID, branch simultaneous edits and let users compare drafts. Merge independent preference fields and prompt on simultaneous changes to the same field. Use tombstones over stale updates. Never union grants. Current denial, stop or revocation wins. The authoritative job journal alone decides effects. Quarantine incompatible schema versions.

## Recovery exercise

Back up opted-in encrypted objects with format version, manifest, checksums, owner, key reference, deletion watermark and restore requirements. Exclude tokens, cookies, live capabilities, transient audio and pending dispatch authority. Separate recoverable backup keys from device-only Keystore keys. Resolve key custody and recovery before enabling backups. Disclose unrecoverable key loss when applicable.

Restore to a staging partition, verify authenticity, integrity, owner, schema and available space, then migrate and compare counts and sampled reads. Fetch current revocations and deletion markers before exposure. Reauthorize connectors. Promote atomically or keep prior partition untouched. Freeze external writes during disaster recovery. Reconcile uncertain receipts before reopening. Proposed drill targets for enrolled daily backup are at most 24 hours of data loss and four hours to recover a reference dataset. Measure from last valid snapshot and outage declaration respectively. Offline-only devices have no remote recovery guarantee.

## F61 · Sync and Conflict Resolution Engine

**APPROVED REQUIREMENT** · Compare versions, resolve conflicts and remove enrolled devices.

**PROPOSED** · Phase 11

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Account sync owns revisions and depends on identity, deletion and schema compatibility. |
| Permission and boundary | Authorize each device. Do not sync raw grants. |
| Offline and failure handling | Queue encrypted deltas and rebase after reconnect. |
| Performance | Batch changes and bound tombstone compaction by device watermarks. |
| Test and acceptance gate | Concurrently edit and delete on separate devices. Converge without resurrecting deleted data. |
| RESEARCH REQUIRED | Should cloud sync use end-to-end encryption and how will search work? |

## F62 · Backup Integrity Verification

**APPROVED REQUIREMENT** · See backup age, included data and last restore drill.

**PROPOSED** · Phase 12

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Backup service owns encrypted snapshots and relies on recoverable keys. |
| Permission and boundary | Separate recovery proof from ordinary sign-in. Exclude authority. |
| Offline and failure handling | Retain eligible local snapshot. Quarantine corrupt or wrong-owner archives. |
| Performance | Verify incrementally and reserve staging space. |
| Test and acceptance gate | Alter one byte and try wrong-owner restore. Both fail before any live change. |
| RESEARCH REQUIRED | Which key custody and retention policy will be offered? |

## F63 · Disaster recovery and rollback

**APPROVED REQUIREMENT** · Restore selected content and see unrecovered items.

**PROPOSED** · Phase 12

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Recovery coordinator owns a staged restore plan and depends on audit and current policy. |
| Permission and boundary | Require owner confirmation and invalidate old leases. |
| Offline and failure handling | Stage offline but block promotion without required revocation evidence. |
| Performance | Measure recovery time on realistic storage and bandwidth. |
| Test and acceptance gate | Interrupt promotion. Reopen one coherent version with no automatic sends. |
| RESEARCH REQUIRED | What recovery objectives are affordable for each tier? |

## F64 · Diagnostics and reliability

**APPROVED REQUIREMENT** · Inspect failures and export a redacted support bundle.

**PROPOSED** · Phase 12

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Diagnostics store owns bounded event codes and depends on consent and health metrics. |
| Permission and boundary | No raw prompts, tokens or private filenames. Preview before export. |
| Offline and failure handling | Keep a local ring buffer and explain missing remote events. |
| Performance | Sample metrics and cap size, age and upload frequency. |
| Test and acceptance gate | Seed synthetic secrets and reproduce a crash. Export must omit every secret while retaining correlation IDs. |
| RESEARCH REQUIRED | Which incident responder receives opt-in reports? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Data Governance](DATA-GOVERNANCE.md) · [Failure Recovery](../architecture/failure-recovery.md)
