# Studios and creative workspaces

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Give each medium its own editing, provenance and export workflow.

A project contains an immutable source reference, editable recipe, model revision, rights notes, output versions and export history. Fork for experiments. Keep partial results private until reviewed. Ask separately to publish or share. Estimate size, price and processing location before a generation. Each studio uses the router and the execution gateway. Respect rights, consent and provider safety constraints. Retain source attribution and disclose synthetic media where applicable.

## F41 · Image Studio

**APPROVED REQUIREMENT** · Generate, mask, edit, compare and export image revisions.

**PROPOSED** · Phase 10

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Project owns layers and depends on image-capable routes. |
| Permission and boundary | Picker for input, strip unnecessary location metadata and preview egress. |
| Offline and failure handling | Edit cached layers. Preserve originals if generation fails. |
| Performance | Tile large images and limit decoded pixels. |
| Test and acceptance gate | Cancel an edit and export a prior version with original dimensions intact. |
| RESEARCH REQUIRED | Which routes support masks and transparent output? |

## F42 · Video Studio

**APPROVED REQUIREMENT** · Arrange clips, storyboard, caption, preview and render.

**PROPOSED** · Phase 10

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Project owns timeline and depends on codec probes and media jobs. |
| Permission and boundary | Require clip and voice rights before cloud render. |
| Offline and failure handling | Edit proxies offline and resume only validated render segments. |
| Performance | Budget disk and thermal load per rendition. |
| Test and acceptance gate | Interrupt render and check that the final export has no repeated segments and retains caption timing. |
| RESEARCH REQUIRED | Which codecs and resolutions meet licensing constraints? |

## F43 · Document Studio

**APPROVED REQUIREMENT** · Extract, annotate, draft and export with page references.

**PROPOSED** · Phase 10

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Workspace owns revisions and depends on safe parsers and OCR. |
| Permission and boundary | Open selected files only. Disable active content. |
| Offline and failure handling | Use installed parsers and flag unreadable pages. |
| Performance | Stream pages and cap decompression. |
| Test and acceptance gate | Use a damaged file. Report skipped pages and preserve the source. |
| RESEARCH REQUIRED | Which formats require exact round-trip fidelity? |

## F44 · Coding Studio

**APPROVED REQUIREMENT** · Explain a selected project, propose diffs and review test results.

**PROPOSED** · Phase 10

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Project owns isolated snapshots and depends on diff viewer and sandbox. |
| Permission and boundary | No secrets, shell or repository writes by default. Approve exact changes. |
| Offline and failure handling | Review cached text. Mark unavailable tests unrun. |
| Performance | Index changed files only and cap build jobs. |
| Test and acceptance gate | Change base revision before apply. Refuse stale patches and never label unrun tests passed. |
| RESEARCH REQUIRED | Which isolated runners meet project requirements? |

## F45 · Research Studio

**APPROVED REQUIREMENT** · Plan queries, compare conflicting evidence and export cited findings.

**PROPOSED** · Phase 10

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Evidence store owns dated source snapshots where permitted and depends on citation verifier. |
| Permission and boundary | Limit queries to approved sources and redact private search terms. |
| Offline and failure handling | Use labeled cached evidence. Mark inaccessible claims unresolved. |
| Performance | Deduplicate requests and cap retrieval depth. |
| Test and acceptance gate | Compare two contradictory dated sources. Both remain attributed and uncertainty is visible. |
| RESEARCH REQUIRED | Which sources allow archiving? |

## F46 · Translation Studio

**APPROVED REQUIREMENT** · Translate segments, edit a glossary and compare originals.

**PROPOSED** · Phase 10

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Project owns language pairs and depends on installed or approved engines. |
| Permission and boundary | Keep private glossaries in their workspace. |
| Offline and failure handling | Use installed pairs and mark unsupported segments. |
| Performance | Batch by language and preserve placeholders. |
| Test and acceptance gate | Round-trip a document containing dates, variables and right-to-left text. Preserve protected tokens and segment order. |
| RESEARCH REQUIRED | Which language pairs require human review? |

## F47 · Creative Studio

**APPROVED REQUIREMENT** · Develop briefs, outlines, storyboards and alternate drafts.

**PROPOSED** · Phase 10

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Project owns branches and depends on persona and artifact registries. |
| Permission and boundary | Import only approved references and review sharing rights. |
| Offline and failure handling | Draft locally and keep unavailable assets linked. |
| Performance | Load thumbnails and active branch only. |
| Test and acceptance gate | Fork two drafts and revert one. The other and source remain unchanged. |
| RESEARCH REQUIRED | Which export bundles retain editable attribution? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Ai Ecosystem](AI-ECOSYSTEM.md) · [Memory And Knowledge](MEMORY-AND-KNOWLEDGE.md) · [Testing And Quality](TESTING-AND-QUALITY.md)
