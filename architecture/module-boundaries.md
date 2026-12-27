# Module boundaries

**PROPOSED · NOT IMPLEMENTED**

| Candidate module | Public contract | Forbidden dependency |
| --- | --- | --- |
| App shell | Routes, composition and lifecycle | Direct provider calls |
| Feature UI | Immutable state and typed intent | Database, vault and sibling internals |
| Domain | Use cases and interfaces | Compose, SDKs and platform storage |
| Identity and policy | Principal and decision references | Model-authored policy rules |
| Data | Partitioned repositories and migrations | UI lifecycle |
| Model runtime | Bounded inference streams | Tool credentials |
| Execution | Journal, reservations and adapter ports | Direct UI decisions |
| Integrations | Validated protocol mapping | Other adapters’ sessions |
| Design | Tokens and accessible controls | Task state ownership |
| Service plane | Scoped APIs, grants and leases | Unscoped device storage |

Compose modules at the application root. Begin as enforceable package boundaries where build complexity warrants it. Require a dependency graph check before extracting modules. Inject test ports for clocks, credentials, policy, provider responses and process restart.

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Android Architecture](../docs/ANDROID-ARCHITECTURE.md)
