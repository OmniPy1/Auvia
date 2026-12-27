# Universal execution engine

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Translate a typed proposal into an independently authorized, observable effect.

An action envelope identifies actor chain, connection, verb, exact resource and version, normalized parameters, sensitivity, policy digest, expected effect, maximum spend, deadline, idempotency key and verifier. The planner proposes. The gateway checks authority and records a durable intent before handing a minimal request to one adapter. Treat its response as data. A verifier compares the receipt or scoped read-back against the declared postcondition. Only then can the coordinator mark completion.

Prefer official APIs. For browser work use a visible isolated session, origin allowlist, fresh target inspection and a preview before submission. Hand sign-in, challenges and ambiguous actions to the user. Computer operation requires a separately paired, revocable companion with session indication and stop control. No unrestricted remote desktop or autonomous AccessibilityService control. On unsupported platforms provide a handoff and wait for evidence.

Classify effects as cancelable before dispatch, reversible by version-checked inverse, compensable by a distinct action or irreversible. Never imply that stopping a job unsends an email. Store the minimum preimage needed for a limited undo window. Run every inverse through current policy and reject conflicts.

## F34 · Universal execution engine

**APPROVED REQUIREMENT** · Preview, approve, track and verify one action or a sequence.

**PROPOSED** · Phase 09

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Gateway owns intent journal and depends on policy, registry and verifier. |
| Permission and boundary | Check binding again at dispatch. Reject arbitrary commands. |
| Offline and failure handling | Local permitted steps only. Reconcile lost replies before retry. |
| Performance | Bound per-target concurrency and deduplicate by stable key. |
| Test and acceptance gate | Lose acknowledgement after a write. Read-back must recover one effect or report uncertain without resending. |
| RESEARCH REQUIRED | Which adapters expose authoritative receipts? |

## F35 · Browser operation

**APPROVED REQUIREMENT** · Review an origin, inspect a proposed change and take over.

**PROPOSED** · Phase 09

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Session sandbox owns ephemeral cookies and depends on supported browser surfaces. |
| Permission and boundary | Never expose authentication fields to model context. Stop on origin changes. |
| Offline and failure handling | Suspend when disconnected. Reinspect after navigation. |
| Performance | Limit screenshot scope, retention and action count. |
| Test and acceptance gate | Replace a target between preview and submit. No action occurs on the changed page. |
| RESEARCH REQUIRED | Which sites permit assisted interaction? |

## F36 · Computer operation

**APPROVED REQUIREMENT** · Pair a supported host and approve a visible, scoped session.

**PROPOSED** · Phase 09

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Companion owns the host session and depends on enrolled device identity. |
| Permission and boundary | Allow listed applications only with local stop and revocation. |
| Offline and failure handling | Expire on heartbeat loss. Never replay stale input. |
| Performance | Bound frame rate and session duration. |
| Test and acceptance gate | Unpair during an action sequence. Further inputs stop and outstanding actions show uncertain. |
| RESEARCH REQUIRED | Which host platforms and distribution policies permit this? |

## F37 · Action Undo Manager

**APPROVED REQUIREMENT** · See undo availability, deadline and remaining effects.

**PROPOSED** · Phase 09

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Undo store owns minimal preimages and depends on adapter inverse semantics. |
| Permission and boundary | Reauthorize inverse and compare current resource revision. |
| Offline and failure handling | Queue a request for review, never an automatic reversal. Expire stale preimages. |
| Performance | Cap undo storage per account. |
| Test and acceptance gate | Edit a resource elsewhere before undo. Preserve the newer version and show a conflict. |
| RESEARCH REQUIRED | Which effects require a compensating action? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Security And Privacy](SECURITY-AND-PRIVACY.md) · [Execution Lifecycle](../architecture/execution-lifecycle.md)
