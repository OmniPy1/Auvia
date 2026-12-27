# Execution lifecycle

**PROPOSED · NOT IMPLEMENTED**

At each dispatch check current ownership, authorization, stop state and reservation. Cancellation before dispatch closes the step. After dispatch it enters reconciliation. Unknown results remain visible.

```mermaid
flowchart TD
  Proposed --> Evaluating
  Evaluating --> Denied
  Evaluating --> Waiting
  Waiting --> Evaluating
  Evaluating --> Reserved
  Reserved --> Cancelled
  Reserved --> Dispatched
  Dispatched --> Verifying
  Dispatched --> Uncertain
  Uncertain --> Verifying
  Verifying --> Confirmed
  Verifying --> Failed
  Verifying --> Uncertain
```

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Universal Execution Engine](../docs/UNIVERSAL-EXECUTION-ENGINE.md)
