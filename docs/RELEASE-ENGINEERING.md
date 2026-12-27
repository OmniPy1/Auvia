# Reproducible release engineering

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Tie each future distribution artifact to reviewed source and evidence.

Pin build tools, wrappers, dependency locks, verification metadata, CI action revisions and environment images. Independently rebuild an unsigned artifact twice in isolated clean environments and compare bytes. Investigate timestamps, file order, generated metadata and native differences before claiming reproducibility. Record signed outputs separately with provenance and signer identity. Protect signing behind reviewed release permissions. Never expose secrets to untrusted pull requests.

Gate rollout on tested upgrades, privacy disclosures, Play declarations, third-party notices, accessibility review and incident drills. Stage gradually with health thresholds and a halt owner. Disable unsafe server features promptly. For an installed bad mobile version prefer a compatible forward fix with a higher version code. Do not assume downgrade or reverse migration is possible.

## F70 · Reproducible Release Engineering

**APPROVED REQUIREMENT** · Inspect source revision, signer, provenance and known issues.

**PROPOSED** · Phase 14

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Release lead owns manifest and depends on clean builds and QA. |
| Permission and boundary | Separate build, approval and signing roles. |
| Offline and failure handling | Retain verified artifacts and halt on missing evidence. |
| Performance | Cache only validated inputs. |
| Test and acceptance gate | Rebuild twice, compare unsigned digests and verify signed lineage. Explain every mismatch before release. |
| RESEARCH REQUIRED | Who controls signing and recovery? |

## F71 · Software Bill of Materials

**APPROVED REQUIREMENT** · Review dependencies and notices per distributed variant.

**PROPOSED** · Phase 14

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Build inventory owns component IDs, versions, hashes, licenses and dependency edges. |
| Permission and boundary | Verify origin and limit write access to protected builds. |
| Offline and failure handling | Use pinned metadata. Missing components block release. |
| Performance | Generate per variant and diff against previous inventory. |
| Test and acceptance gate | Introduce a native transitive dependency. It appears in the SBOM and review diff. |
| RESEARCH REQUIRED | Which CycloneDX version and distribution format? |

## F72 · Dependency and license scanning

**APPROVED REQUIREMENT** · Understand blocked components and approved exceptions.

**PROPOSED** · Phase 14

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Security and rights reviewers own findings and expiry dates. |
| Permission and boundary | Block unresolved critical issues and unknown redistribution rights. |
| Offline and failure handling | Use dated local advisories for development. Require current evidence before promotion. |
| Performance | Scan changed dependencies continuously and entire graph at release. |
| Test and acceptance gate | Insert an unknown license and an expired waiver. Both must stop promotion. |
| RESEARCH REQUIRED | Which advisory feeds and review roles are available? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Testing And Quality](TESTING-AND-QUALITY.md) · [Licensing Review](../research/LICENSING-REVIEW.md)
