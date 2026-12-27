# AI chat and model marketplace

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Give each conversation an explicit model, location, context and cost boundary.

## Model registry

Identify a model by publisher, endpoint, region, model revision and runtime build. Keep capability evidence per connection for text, image, audio, files, structured responses, context, tool schema, streaming and cancellation. Show unknowns as unavailable. Cards show download size, working memory estimate, language, license, data handling, billing unit, evaluation date and supported tasks. Separate discovery, acquisition, verification, activation and retirement.

Stream into a draft turn using monotonically increasing event offsets. Persist the final response with route, input references and usage. A cancelled generation keeps a labeled partial answer. Regeneration creates a sibling, preserving prior citations. Switching a model never implicitly uploads old turns. Preview history selection before crossing a boundary.

For installation check storage for a staged copy, verify publisher and digest, validate format limits, probe in isolation and swap a pointer atomically. Preserve a known-good version unless revoked. Do not bundle unlicensed weights or load downloaded native extensions. Remote endpoint registration includes origin validation, authentication mode, capability probe and a harmless response fixture. Reject undocumented redirects.

## F16 · AI chat

**APPROVED REQUIREMENT** · Create, search, branch, edit, attach, stream, stop and resume conversations.

**PROPOSED** · Phase 05

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Conversation repository owns turns and attachments. Depends on session, router and journal. |
| Permission and boundary | Use the system picker for selected files and preview external context. |
| Offline and failure handling | Compose offline and use installed eligible models. Preserve partial output after disconnect. |
| Performance | Page history and batch streamed updates. |
| Test and acceptance gate | Cancel one stream and retry. Keep both branches distinct with exactly one final response per generation. |
| RESEARCH REQUIRED | Which file formats and size limits are supportable? |

## F17 · Model marketplace

**APPROVED REQUIREMENT** · Compare, download, verify, update and remove local models or connect hosted ones.

**PROPOSED** · Phase 05

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Registry owns manifests. The user owns installation choices and depends on publisher review. |
| Permission and boundary | Signed inventory, rights review and explicit metered download approval. |
| Offline and failure handling | Show cached cards with age. Failed checks leave the last safe model active. |
| Performance | Resume by validated range and cap parallel downloads. |
| Test and acceptance gate | Corrupt a staged package and exhaust storage. Neither replaces the working revision. |
| RESEARCH REQUIRED | Which publishers allow redistribution and mirrors? |

## F18 · Local AI runtimes

**APPROVED REQUIREMENT** · Choose offline inference and see memory fit before loading.

**PROPOSED** · Phase 05

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Runtime manager owns sessions and depends on device probes and validated weights. |
| Permission and boundary | No network in local-only sessions. Isolate parsers and restrict file access. |
| Offline and failure handling | Require installed compatible assets. On allocation failure offer a smaller local choice. |
| Performance | Limit context, resident sessions and thermal load. |
| Test and acceptance gate | Disconnect all networking and run a fixture. Observe zero external requests and graceful memory rejection. |
| RESEARCH REQUIRED | Which runtime and quantization pass device tests? |

## F19 · Cloud, custom and self-hosted models

**APPROVED REQUIREMENT** · Select a hosted provider or explicitly trusted private endpoint.

**PROPOSED** · Phase 05

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Adapter registry pins origin, protocol and account. Broker owns server secrets. |
| Permission and boundary | Require authenticated transport, explicit endpoint trust and per-destination consent. |
| Offline and failure handling | Queue drafts only. Stop on auth or capability mismatch and offer reconnect. |
| Performance | Cap stream length, request time and cost per turn. |
| Test and acceptance gate | Return an incompatible schema or change origin. Block the call without credential forwarding. |
| RESEARCH REQUIRED | Which endpoints support structured tools, cancellation and reliable billing? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Model Routing](MODEL-ROUTING.md) · [Device Intelligence](DEVICE-INTELLIGENCE.md) · [Local Ai Runtimes](../research/LOCAL-AI-RUNTIMES.md)
