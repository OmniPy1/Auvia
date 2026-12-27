# Universal model router

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Choose an eligible model without silently changing the user’s privacy or spending decision.

## Decision order

1. Build a request contract from task type, modality, language, context plus output reserve, required tools, account pin, privacy ceiling, offline flag, deadline and budget.
2. Intersect grants, allowed destinations, license, capabilities, current availability, device fit and health. Unknown cost blocks a capped paid call. Reject a pinned model explicitly if it fails. Never loosen constraints to produce an answer.
3. For Auto rank survivors using task-specific measured quality, expected latency, estimated total cost, energy and user preference. Normalize only comparable measurements. Break ties by saved preference then stable model ID. Record reasons for exclusions and show a short explanation.
4. Reserve the upper cost bound including tool calls and retries. Require an updated preview if destination, data or price changes. Reconcile actual usage and retain unresolved charges as pending. Do not spend a reservation twice.

Example fixture — a private document requires 8k input and 2k output. A 4k local model fails fit. A hosted 128k model fails privacy. With no eligible candidate, offer a local split with an explicit quality warning or let the user change policy. A provider error after streaming produces a partial response, never an invisible switch to another processor.

## F20 · Universal model router

**APPROVED REQUIREMENT** · Choose a pinned route or inspect an automatic recommendation.

**PROPOSED** · Phase 05

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Router owns the decision record and depends on registry, policy, telemetry and spend ledger. |
| Permission and boundary | Hard gates precede preference. Each fallback repeats consent and authorization. |
| Offline and failure handling | Recompute from eligible local candidates. Otherwise save a draft with a reason. |
| Performance | Cache static capability facts and invalidate stale health separately. |
| Test and acceptance gate | Permute candidate order and inject a cheaper disallowed model. The same eligible result or explicit refusal must occur. |
| RESEARCH REQUIRED | How should quality and latency weights vary by task? |

## F21 · Model Drift Monitor

**APPROVED REQUIREMENT** · See warnings and pin or retire a deteriorating revision.

**PROPOSED** · Phase 05

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Evaluation service owns versioned synthetic baselines and depends on prompt fixtures. |
| Permission and boundary | No private prompts in monitoring by default. Review before reactivation. |
| Offline and failure handling | Use last approved local version unless revoked. Quarantine an unexpected change. |
| Performance | Sample bounded canaries outside interactive requests. |
| Test and acceptance gate | Inject a regression in tool selection. Block promotion, explain the failed slice and retain the previous eligible route. |
| RESEARCH REQUIRED | What sample size separates variance from meaningful drift? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Ai Ecosystem](AI-ECOSYSTEM.md) · [Testing And Quality](TESTING-AND-QUALITY.md)
