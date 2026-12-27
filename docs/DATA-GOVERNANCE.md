# Data governance and consent

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Let the owner predict, inspect and limit each use of personal data.

## Data Classification and Lifecycle Engine

Attach owner, source connection, purpose, sensitivity, consent reference, creation and expiry times, lineage and deletion version to each object. Join inputs at the highest sensitivity and intersect allowed destinations. Unknown data defaults to restricted pending local review. A private summary of public facts remains private. Derived artifacts inherit the earliest applicable expiry.

| Class | Default destination | Retention proposal |
| --- | --- | --- |
| Public | Approved public source or local processing | Refresh cache by source terms |
| Personal | Account partition, selected processors after consent | Keep saved work until deletion or configured expiry |
| Sensitive | Local only by default | Keep minimum needed, no cloud backup by default |
| Restricted | Isolated approved surface only | Exclude from remote generation, traces and backup |
| Credential | Dedicated vault only | Rotate on compromise and invalidate on disconnect |

Use separate consent for cloud inference, durable memory, sync, diagnostics, delegated execution and third-party sharing. A preview shows fields, destination, account, purpose, retention uncertainty, estimate, effect and reversibility. Confirm only the displayed operation or an explicit bounded policy. Log an opaque event ID, payload digest, scope, expiry and decision without retaining the raw preview. The Data Flow Explorer joins these events to actual receipts. Report third-party deletion separately from local erasure. See the [deletion protocol](MEMORY-AND-KNOWLEDGE.md).

## F12 · Data Classification and Lifecycle Engine

**APPROVED REQUIREMENT** · See labels and expiry on saved objects.

**PROPOSED** · Phase 03

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Object catalog owns lineage, purposes and tombstones. Classifiers depend on source metadata. |
| Permission and boundary | Owners may tighten labels. Lowering sensitivity requires review. |
| Offline and failure handling | Classify locally and block uncertain exports. Retry interrupted purges. |
| Performance | Batch expiry sweeps and enforce logical expiry at read time. |
| Test and acceptance gate | Summarize mixed data. The output inherits the strictest label and expired rows are invisible before cleanup. |
| RESEARCH REQUIRED | Which retention defaults vary by jurisdiction? |

## F13 · Privacy Impact Preview

**APPROVED REQUIREMENT** · Review the exact recipient, fields and cost before agreeing.

**PROPOSED** · Phase 03

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Policy owns the immutable preview bound to canonical planned inputs. |
| Permission and boundary | Require unlocked confirmation for sensitive transfers. Denials cannot be overridden. |
| Offline and failure handling | Local preview can show unavailable remote facts and disable confirmation. |
| Performance | Compute field summaries without copying whole files. |
| Test and acceptance gate | Alter destination after preview. Dispatch must require a fresh review. |
| RESEARCH REQUIRED | Which processors can attest retention? |

## F14 · Consent Ledger

**APPROVED REQUIREMENT** · Inspect and withdraw grants by purpose and account.

**PROPOSED** · Phase 03

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Ledger owns versioned decisions consumed by policy and audit. |
| Permission and boundary | Append revocations. Never restore an old allow from a backup. |
| Offline and failure handling | Withdraw locally immediately. Flag pending remote acknowledgement. |
| Performance | Index active decisions by scope and epoch. |
| Test and acceptance gate | Withdraw during a queued operation. The next dispatch at the informed authority must fail. |
| RESEARCH REQUIRED | How long should minimal denial evidence remain? |

## F15 · Data Flow Explorer

**APPROVED REQUIREMENT** · Follow a result from source to model, tool and storage.

**PROPOSED** · Phase 06

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Lineage view joins object IDs, consent decisions and receipts within one partition. |
| Permission and boundary | Mask private fields and require unlock for detail. |
| Offline and failure handling | Display known hops and label missing remote evidence. |
| Performance | Load graph neighborhoods on demand. |
| Test and acceptance gate | Trace a redacted summary to two inputs. Show both, omitted fields and actual recipients without exposing deleted text. |
| RESEARCH REQUIRED | What processor metadata can be verified independently? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Security And Privacy](SECURITY-AND-PRIVACY.md) · [Reliability And Recovery](RELIABILITY-AND-RECOVERY.md)
