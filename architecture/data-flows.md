# Context and effect flow

**PROPOSED · NOT IMPLEMENTED**

Read permission on a source and transfer permission to a model are distinct. Only the authorized subset reaches inference. A proposed action is evaluated again.

```mermaid
sequenceDiagram
  participant User
  participant Client
  participant Policy
  participant Model
  participant Gateway
  User->>Client: Select account and inputs
  Client->>Policy: Check retrieval and destination
  alt Approved context
    Policy-->>Client: Minimum authorized fields
    Client->>Model: Filtered context
    Model-->>Client: Proposed action
    Client->>Policy: Check exact effect and consent
    Policy-->>Gateway: Issue only if authorized
    Gateway-->>Client: Verified receipt or uncertainty
  else Denied
    Policy-->>Client: Explain withheld fields
  end
```

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Data Governance](../docs/DATA-GOVERNANCE.md)
