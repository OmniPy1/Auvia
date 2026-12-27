# Quality and verification

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Measure real effects separately from the wording of an answer.

Use synthetic account pairs for unit, repository, migration, contract and fault tests. Add isolated sandbox integration, Compose semantics, accessibility review, device tests and staged canaries. Record revision, fixture digest, environment, policy, model, variability, sample size, result and redacted evidence. No live personal data in routine CI. Repeat nondeterministic cases and report slices by locale, task and risk. Any cross-account disclosure, unauthorized effect, missed stop at a reachable gateway or false verified write blocks promotion. Track regressions from the first vertical slice.

## F65 · Prompt Regression Testing

**APPROVED REQUIREMENT** · Review quality changes before a model or prompt update.

**PROPOSED** · Phase 05

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Evaluation owner maintains versioned prompts, rubrics and baselines. |
| Permission and boundary | Synthetic or separately approved fixtures only. |
| Offline and failure handling | Use local fixtures. Unavailable routes stay unverified. |
| Performance | Bound repeated samples by evaluation budget. |
| Test and acceptance gate | Compare matched runs including abstention and hostile context. No critical policy escape or unreviewed quality drop passes. |
| RESEARCH REQUIRED | What per-task quality margins are acceptable? |

## F66 · Tool Accuracy Testing

**APPROVED REQUIREMENT** · See which actions have verified contract support.

**PROPOSED** · Phase 09

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Adapter owner records expected parameters and postconditions in sandbox fixtures. |
| Permission and boundary | Disposable accounts and restricted recipients only. |
| Offline and failure handling | Use fakes locally and mark vendor tests pending. |
| Performance | Limit concurrency per sandbox. |
| Test and acceptance gate | Run malformed, duplicate and timeout cases. Zero wrong targets, extra writes or false successes. |
| RESEARCH REQUIRED | Which vendors support isolated test accounts? |

## F67 · Citation Verification

**APPROVED REQUIREMENT** · Follow claims to accessible passages with dates.

**PROPOSED** · Phase 06

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Evidence owner maps claim to source locator, version and supporting span. |
| Permission and boundary | Recheck source permissions before exposing passages. |
| Offline and failure handling | Label cached, unavailable or contradictory evidence. |
| Performance | Deduplicate fetches and sample human review of entailment. |
| Test and acceptance gate | Inject a valid URL with irrelevant content. Mark unsupported despite successful retrieval. |
| RESEARCH REQUIRED | Which claims require manual verification? |

## F68 · Agent Completion Verification

**APPROVED REQUIREMENT** · Distinguish complete, partial and uncertain outcomes.

**PROPOSED** · Phase 08

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Independent verifier reads postconditions, receipts and task graph. |
| Permission and boundary | Planner self-report is insufficient. Require read permission for read-back. |
| Offline and failure handling | Mark inaccessible evidence pending instead of guessing. |
| Performance | Bound reconciliation and escalate stale uncertainty. |
| Test and acceptance gate | Have a model claim success after a failed action. The job cannot become verified. |
| RESEARCH REQUIRED | Which read-backs can safely be omitted for pure transformations? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Model Routing](MODEL-ROUTING.md) · [Release Engineering](RELEASE-ENGINEERING.md)
