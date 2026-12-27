# Connectors and integrations

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Connect services through inspectable, versioned contracts.

Each manifest binds publisher, version, digest, host, auth scheme, minimum scopes per verb, schema, data classes, limits, retry semantics, read-back, undo, lifecycle and support contact. Distinguish read, draft, send, overwrite and delete. Calendar search never implies invite permission. A storage grant never implies model upload permission.

Intake verifies publisher identity independently from artifact signature. Validate integrity, provenance, license, declared endpoints, schema compatibility and sample behavior in quarantine. Show permission changes before activation. Pin supported versions and expire trust metadata. On key compromise block affected digests, invalidate outstanding capabilities, notify owners, inspect receipts and roll back only to a still-trusted version. Keep Play-distributed packages declarative and bounded. No downloaded native or arbitrary executable plug-ins.

## F38 · Universal connectors

**APPROVED REQUIREMENT** · Connect productivity, storage, developer and model services and inspect per-action support.

**PROPOSED** · Phase 09

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Adapter registry owns capabilities and depends on identity, policy and execution. |
| Permission and boundary | Bind tool ID to publisher and account. Treat MCP descriptions and output as untrusted. |
| Offline and failure handling | Serve permitted cached reads with age. Pause writes on authentication failure. |
| Performance | Page results, honor rate signals and cap response bytes. |
| Test and acceptance gate | Give read-only access and request a write. No mutation reaches the adapter. |
| RESEARCH REQUIRED | Which integrations have viable test tenants? |

## F39 · Connector Supply-Chain Security

**APPROVED REQUIREMENT** · Review risk, update differences and quarantine status.

**PROPOSED** · Phase 09

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Review service owns dependency graph and depends on SBOM and revocation feed. |
| Permission and boundary | Block undeclared origins, revoked versions and unknown code. |
| Offline and failure handling | Do not admit new releases with stale verification data. |
| Performance | Recheck only affected dependency closures. |
| Test and acceptance gate | Revoke a shared dependency. Every dependent version is blocked before its next dispatch at the informed gateway. |
| RESEARCH REQUIRED | Who operates the incident feed? |

## F40 · Publisher verification and signed packages

**APPROVED REQUIREMENT** · Inspect publisher evidence, signature status and version history.

**PROPOSED** · Phase 09

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Trust store owns publisher keys and approved artifact digests. |
| Permission and boundary | Separate publishing and approval roles. Verify signatures and rollback eligibility. |
| Offline and failure handling | Reject unknown signers offline and retain valid pinned assets. |
| Performance | Verify streams during staging and cache by digest plus trust epoch. |
| Test and acceptance gate | Swap bytes or use a retired signing key. Both versions fail admission. |
| RESEARCH REQUIRED | Which signing and key recovery process will be used? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Multi Account Identity](MULTI-ACCOUNT-IDENTITY.md) · [Mcp And Agent Standards](../research/MCP-AND-AGENT-STANDARDS.md) · [Release Engineering](RELEASE-ENGINEERING.md)
