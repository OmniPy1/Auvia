# Model Context Protocol and agent interoperability

**RESEARCH REQUIRED · Evidence snapshot 2026-12-26**

**Confirmed facts.** The latest selector reviewed resolved to 2026-07-28 (M4–M6). This revision uses stateless requests with version and client capabilities in metadata, supports server/discover and moves tasks into an extension. The 2025-11-25 revision uses initialization and describes experimental tasks (M1–M3). Pin the tested revision and record it in each compatibility report.

**PROPOSED.** Keep separate revision adapters. Reject unsupported versions and unknown required extensions. Validate authorization server metadata, issuer responses, intended resource and token audience. Never forward a tool server token to another endpoint. Review changed tool schemas before use. Bind remote task handles to origin, owner and job. MCP provides no substitute for local consent, durable execution or verification.

**RESEARCH REQUIRED.** Run interoperability fixtures for discovery, pagination, malformed tool output, changed publisher, interrupted streams and extension absence. Evaluate other agent protocols only after identity, cancellation and delegation semantics are mapped.


## Primary sources reviewed 2026-12-26

- [M1 · MCP 2025 authorization](https://modelcontextprotocol.io/specification/2025-11-25/basic/authorization)
- [M2 · MCP 2025 lifecycle](https://modelcontextprotocol.io/specification/2025-11-25/basic/lifecycle)
- [M3 · MCP 2025 tasks](https://modelcontextprotocol.io/specification/2025-11-25/basic/utilities/tasks)
- [M4 · MCP specification selector](https://modelcontextprotocol.io/specification/latest)
- [M5 · MCP July 2026 changes](https://modelcontextprotocol.io/specification/2026-07-28/changelog)
- [M6 · MCP July 2026 authorization](https://modelcontextprotocol.io/specification/2026-07-28/basic/authorization)
- [P6 · Native OAuth RFC 8252](https://www.rfc-editor.org/rfc/rfc8252)
- [P7 · OAuth security RFC 9700](https://www.rfc-editor.org/rfc/rfc9700)

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Research References](../docs/RESEARCH-REFERENCES.md)
