# Memory, personal knowledge and knowledge graph

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Make remembered information inspectable, correctable and removable.

Distinguish current context, explicit saved preferences, episodic notes, imported documents and inferred links. Temporary chat excludes durable memory writes. Ask before saving inferred personal facts and show source, confidence and last review. Store originals separately from chunks, embeddings, summaries, edges and caches. Enforce ownership and current source rights before similarity search and again on returned fragments. Deduplicate by owner, source revision and chunk. Use lexical retrieval when an embedding runtime is missing.

## Selective deletion protocol

Preview selected objects and derivatives separately from original external files. On confirmation increment deletion version, tombstone roots and deny reads immediately. Traverse lineage to drop vectors, graph edges, caches and summaries. Recompute shared summaries from surviving inputs only. Propagate opaque deletion markers to enrolled devices. Require a fresh snapshot for devices older than the retained deletion history. Reapply the current deletion ledger before indexing any restore. If unavailable, quarantine the snapshot. Display pending devices, immutable-backup expiry and third-party limitations separately.

## F22 · Personal memory

**APPROVED REQUIREMENT** · Pin, correct, forget or pause saved facts and inspect their source.

**PROPOSED** · Phase 06

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | User owns memory entries. Memory service depends on consent, provenance and expiry. |
| Permission and boundary | No implicit sensitive learning or sharing across personas with different scopes. |
| Offline and failure handling | Save authorized records locally. Queue sync only when enrolled. |
| Performance | Bound retrieved snippets by relevance and token allowance. |
| Test and acceptance gate | Correct a preference then start a temporary chat. No superseded fact is used and no memory is written by that chat. |
| RESEARCH REQUIRED | Which categories warrant periodic confirmation? |

## F23 · Personal knowledge

**APPROVED REQUIREMENT** · Import selected documents and search with source passages.

**PROPOSED** · Phase 06

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Document store owns encrypted originals and derivative indexes keyed by connection. |
| Permission and boundary | Require picker or connector grant. Recheck source rights before retrieval. |
| Offline and failure handling | Use eligible cached sources only while rights remain valid. Mark stale references. |
| Performance | Chunk incrementally and pause indexing under pressure. |
| Test and acceptance gate | Remove a source grant mid-query. Exclude its snippets from both response and citations. |
| RESEARCH REQUIRED | How long may an offline source entitlement remain valid? |

## F24 · Knowledge graph

**APPROVED REQUIREMENT** · Browse relationships and distinguish explicit links from suggestions.

**PROPOSED** · Phase 06

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Graph projection owns typed edges with confidence and evidence IDs. |
| Permission and boundary | Limit traversal to authorized nodes and prevent leaking hidden node counts. |
| Offline and failure handling | Use local snapshot and suppress unverifiable edges. |
| Performance | Bound traversal depth and fan-out. |
| Test and acceptance gate | Create a cycle and revoke one node. Traversal terminates and the node disappears from every visible path. |
| RESEARCH REQUIRED | How should conflicting entity matches be presented? |

## F25 · Selective Memory Deletion

**APPROVED REQUIREMENT** · Erase a fact and see derivative and remote cleanup progress.

**PROPOSED** · Phase 06

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Deletion ledger owns monotonic markers and depends on reverse lineage and sync. |
| Permission and boundary | Confirm scope and distinguish external originals. Revocations dominate restored data. |
| Offline and failure handling | Hide immediately on device. Retry cleanup safely until acknowledged. |
| Performance | Deduplicate purge jobs and page large dependency sets. |
| Test and acceptance gate | Restore an old snapshot after deletion. The fact must be absent from retrieval, graph, summaries and replay. |
| RESEARCH REQUIRED | How long can old devices remain enrolled before rebootstrap? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Data Governance](DATA-GOVERNANCE.md) · [Reliability And Recovery](RELIABILITY-AND-RECOVERY.md)
