# Failure and recovery

**PROPOSED · NOT IMPLEMENTED**

Retry only a safe or provably unapplied request within deadline and budget. Lost acknowledgements require reconciliation. If read-back is unavailable, keep the outcome uncertain and escalate to the owner.

```mermaid
flowchart TD
  Failure --> BeforeDispatch
  Failure --> UnknownEffect
  BeforeDispatch --> CheckPolicy
  CheckPolicy --> Retry
  CheckPolicy --> Halt
  UnknownEffect --> Reconcile
  Reconcile --> Confirmed
  Reconcile --> Review
  Reconcile --> ProvenAbsent
  ProvenAbsent --> CheckPolicy
```

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Reliability And Recovery](../docs/RELIABILITY-AND-RECOVERY.md)
