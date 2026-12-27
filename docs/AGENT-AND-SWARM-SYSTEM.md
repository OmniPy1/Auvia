# Agents, teams and swarm orchestration

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Turn a goal into bounded work whose results the user can verify.

Define each agent by version, purpose, input and output schema, permitted tools, model constraints, memory scope, budget and completion test. A skill describes a reusable transformation with fixtures and declared effects. A workflow fixes order, branching, timeouts and compensations. Keep drafts, simulations and published versions separate.

The coordinator validates a dependency graph, rejects cycles and allocates child budgets from one parent reservation. Each child receives the intersection of its role, parent grant and current policy. A team uses named roles. A swarm can fan out dynamically within a fixed concurrency, cost, depth and time limit. Merge only attributed results. A disagreement goes to review with alternatives. One writer holds a fenced lease per mutable target. Cancel descendants and release unused reservations on stop. Phase 08 exercises isolated reasoning and simulated tools only. Live effects require phase 09.

## F29 · Agent Studio

**APPROVED REQUIREMENT** · Define agents, simulate a goal and inspect version differences.

**PROPOSED** · Phase 08

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Workspace owns agent definitions. Planner depends on model and policy contracts. |
| Permission and boundary | Preview uses synthetic inputs and has no external authority. |
| Offline and failure handling | Edit offline. Block publication of invalid schemas. |
| Performance | Limit simulation steps and output size. |
| Test and acceptance gate | Load a cyclic workflow and ensure no task starts. |
| RESEARCH REQUIRED | Which authoring mode suits novices? |

## F30 · Skills Studio

**APPROVED REQUIREMENT** · Compose reusable typed steps with test cases.

**PROPOSED** · Phase 08

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Skill registry owns versioned schemas and compatibility ranges. |
| Permission and boundary | Reject executable payloads and undeclared tools. |
| Offline and failure handling | Run safe local fixtures. Pin the prior version on failed validation. |
| Performance | Cache schema validation by digest. |
| Test and acceptance gate | Change a required field. Dependent agents must show incompatibility before execution. |
| RESEARCH REQUIRED | How should schema deprecation be scheduled? |

## F31 · Agents and subagents

**APPROVED REQUIREMENT** · Delegate a step and inspect responsibility, cost and progress.

**PROPOSED** · Phase 08

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Task journal owns child records and depends on bounded delegation. |
| Permission and boundary | Children cannot enlarge scope, spend ceiling or memory access. |
| Offline and failure handling | Checkpoint eligible local work. Cancel orphaned children. |
| Performance | Reserve before spawn and bound depth. |
| Test and acceptance gate | Request nested work past the depth limit. No excess child starts or incurs cost. |
| RESEARCH REQUIRED | What parent and child limits fit each device tier? |

## F32 · Teams and swarm orchestration

**APPROVED REQUIREMENT** · Compare parallel findings and resolve disagreement.

**PROPOSED** · Phase 08

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Coordinator owns graph and merge records. Depends on journal and isolation. |
| Permission and boundary | Separate scratch spaces and serialize conflicting writes. |
| Offline and failure handling | Keep complete branches and flag incomplete dependencies. |
| Performance | Bound concurrency and cancel redundant work. |
| Test and acceptance gate | Make two branches update one target. Only one current writer can proceed. |
| RESEARCH REQUIRED | Which task classes benefit from multiple models? |

## F33 · Workflow and agent marketplace

**APPROVED REQUIREMENT** · Review, install, pin, fork and roll back reusable workflows and agents.

**PROPOSED** · Phase 09

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Catalog owns signed releases and depends on publisher verification. |
| Permission and boundary | Installation grants no account access. Require fresh scope review at use. |
| Offline and failure handling | Use nonrevoked cached versions under valid policy. Quarantine uncertain updates. |
| Performance | Deduplicate by publisher, ID and digest. |
| Test and acceptance gate | Upgrade with added scopes. Execution waits for review and prior valid workflows remain selectable. |
| RESEARCH REQUIRED | How will moderation and publisher disputes work? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Universal Execution Engine](UNIVERSAL-EXECUTION-ENGINE.md) · [Connector Ecosystem](CONNECTOR-ECOSYSTEM.md)
