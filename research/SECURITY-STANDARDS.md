# Security and quality baselines

**RESEARCH REQUIRED · Evidence snapshot 2026-12-26**

**Confirmed references.** MASVS groups mobile security controls. OWASP GenAI identifies model application risks. NIST AI RMF 1.0 supplies Govern, Map, Measure and Manage functions. Use the pinned publication S8 rather than silently adopting revisions from S3. SSDF 1.1 concerns secure development. SLSA documents provenance and CycloneDX describes a bill of materials.

| Proposed mapping | Evidence required |
| --- | --- |
| MASVS storage, authentication and network | Backup exclusion, account race, transport and logging tests |
| GenAI prompt injection and excessive agency | Hostile content cannot expand grants or perform writes |
| AI RMF | Risk owner, flow diagram, measured drift and rollback decision |
| SSDF and SLSA | Reviewed changes, trusted inputs and independent rebuild |
| CycloneDX | Per-variant component graph and reviewed omissions |
| WCAG 2.2 as a design reference | Contrast, focus and accessible alternative review plus Android-specific tests |

**RESEARCH REQUIRED.** Select control versions, independent assessment scope and residual risk owners. No certification or compliance claim follows from this mapping.


## Primary sources reviewed 2026-12-26

- [S1 · OWASP MASVS](https://mas.owasp.org/MASVS/)
- [S2 · OWASP GenAI risks](https://genai.owasp.org/llm-top-10/)
- [S3 · NIST framework landing page](https://www.nist.gov/itl/ai-risk-management-framework)
- [S4 · NIST SSDF 1.1](https://csrc.nist.gov/pubs/sp/800/218/final)
- [S5 · SLSA provenance 1.1](https://slsa.dev/spec/v1.1/provenance)
- [S6 · CycloneDX overview](https://cyclonedx.org/specification/overview/)
- [S7 · WCAG 2.2](https://www.w3.org/TR/WCAG22/)
- [S8 · NIST AI RMF 1.0](https://doi.org/10.6028/NIST.AI.100-1)
- [A6 · Android Keystore](https://developer.android.com/privacy-and-security/keystore)

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Research References](../docs/RESEARCH-REFERENCES.md)
