# System architecture

**PROPOSED · NOT IMPLEMENTED**

The native client owns interaction and local state. An optional service plane brokers confidential authentication, durable remote leases and explicitly enabled sync. Model workers and connector adapters receive scoped requests. A separate decision service evaluates policy at each privileged boundary. The same logical contract applies to local operations without requiring a remote policy call for offline-safe work.

| Domain | Authoritative writer | Consistency rule |
| --- | --- | --- |
| Identity and consent | Session registry and ledger | Current grant epoch wins |
| User content | Account repository | Revisioned objects with deletion markers |
| Model capability | Verified registry | Version and expiry bound to endpoint |
| External actions | Gateway intent journal plus provider receipts | Single active lease and independent reconciliation |
| Usage | Reservation ledger | Atomic debit before launch and settlement after usage |
| Appearance | Settings repository | Atomic validated snapshot |
| Health and replay | Redacted projections | Eventual view with freshness, never authority |

Use stable IDs for workspace, connection, conversation, turn, task, step, attempt and artifact. Include schema version, correlation ID, source revision and timestamp on events. Ordering follows journal sequence, never device time alone. Consumers deduplicate by event ID. Store large assets by scoped reference. Fail closed if schema or authorization cannot be validated.

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [System Context](../architecture/system-context.md) · [Module Boundaries](../architecture/module-boundaries.md) · [Data Flows](../architecture/data-flows.md) · [Trust Boundaries](../architecture/trust-boundaries.md) · [Execution Lifecycle](../architecture/execution-lifecycle.md) · [Failure Recovery](../architecture/failure-recovery.md)
