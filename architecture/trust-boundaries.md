# Trust boundaries

**PROPOSED · NOT IMPLEMENTED**

The model proposes. Only the gateway can redeem a bounded grant. The vault supplies a scoped handle to the adapter after all checks. Denial produces a reason and no dispatch.

```mermaid
flowchart TD
  UntrustedContent --> Firewall
  Firewall --> Planner
  Planner --> Policy
  Consent --> Policy
  StopEpoch --> Policy
  Policy --> Denial
  Policy --> Gateway
  Gateway --> Adapter
  Vault --> Adapter
  Adapter --> Provider
```

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Security And Privacy](../docs/SECURITY-AND-PRIVACY.md)
