# System context

**PROPOSED · NOT IMPLEMENTED**

A local-only turn stops at the local runtime. Delegation adds a separate service boundary. Both paths write scoped evidence.

```mermaid
flowchart TD
  Owner --> Android
  Android --> Policy
  Policy --> LocalRuntime
  Policy --> Broker
  Broker --> HostedModel
  Broker --> Connector
  LocalRuntime --> Journal
  HostedModel --> Journal
  Connector --> Journal
```

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [System Architecture](../docs/SYSTEM-ARCHITECTURE.md)
