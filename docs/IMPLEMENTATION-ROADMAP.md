# Implementation roadmap

**PROPOSED · NOT IMPLEMENTED**

The sequence is a proposed dependency order. A milestone closes only with linked evidence. A parallel prototype does not close an earlier security gate. Start policy, privacy, tests, migrations, accessibility and dependency review at the first affected change. Later phases integrate and verify them across the whole product.

| Phase | Milestone | Requires | Risk | Exit deliverable |
| --- | --- | --- | --- | --- |
| 01 | Foundation | – | Medium | Reconcile source scope, define labels, identify licensing and ownership gaps |
| 02 | Architecture and threat modeling | 01 | High | Map all actors, permissions and data exits before live integration |
| 03 | Identity and credentials | 02 | Critical | Establish local partition, policy, ledger, storage and real provider connection contracts |
| 04 | Design and navigation | 03 | Medium | Deliver adaptive shell, tokens, studio preview and accessible local navigation |
| 05 | AI infrastructure | 03 04 | High | Admit one verified local runtime and one brokered remote route with budget controls |
| 06 | Memory and isolation | 03 05 | Critical | Add owner-filtered retrieval, lineage, knowledge graph and deletion |
| 07 | Voice | 04 05 06 | High | Prove recording, playback and identity selection with visible routing |
| 08 | Agents and teams | 05 06 07 | Critical | Simulate bounded child graphs, completion checks and Mission Control |
| 09 | Connectors and execution | 03 08 | Critical | Admit signed contracts, gated writes, undo and supported assisted operations |
| 10 | Studios | 06 07 09 | High | Integrate versioned creative projects and scoped exports across all seven media |
| 11 | Autonomy and continuity | 03 06 09 10 | Critical | Add durable scheduling, bounded cloud leases and handoff between enrolled devices |
| 12 | Recovery and operations | 06 11 | Critical | Prove backup integrity, redacted diagnostics, replay and recovery |
| 13 | Compatibility and performance | 04 07 10 11 12 | High | Qualify physical device tiers, localization, accessibility and service continuity |
| 14 | Integration and release preparation | 01 02 03 04 05 06 07 08 09 10 11 12 13 | Critical | Reconcile evidence, rights, policy, reproducibility and rollback readiness |

**Critical** covers isolation, irreversible effects, authority or recovery. Require independent review before enabling affected operations. **High** covers provider, platform or quality uncertainty. Require targeted failure evidence. **Medium** covers reversible scope and presentation work. Require peer review and user journey checks. No fixed dates or release commitments are assumed.

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Phases](../planning/PHASES.md) · [Feature Dependencies](../planning/FEATURE-DEPENDENCIES.md) · [Acceptance Criteria](../planning/ACCEPTANCE-CRITERIA.md) · [Implementation Checklist](../planning/IMPLEMENTATION-CHECKLIST.md) · [Priorities](../planning/PRIORITIES.md)
