# Provider authentication and model compatibility

**RESEARCH REQUIRED · Evidence snapshot 2026-12-26**

The second column records documentation evidence. The third is a proposed gate. No provider integration has passed a production test.

| Target | Confirmed mechanism or limitation | RESEARCH REQUIRED before activation |
| --- | --- | --- |
| Google | AuthorizationClient can request and revoke user data access (P1) | Register Android client, verify scope review, account selection and sign-in separately |
| Microsoft | MSAL Android supports single and multiple account configurations (P2) | Verify tenant restrictions, broker policy and Graph scopes |
| GitHub | OAuth app web flow documents PKCE and requires a secret at exchange (P3) | Broker confidential exchange or validate an alternative official flow, constrain repository access |
| OpenAI | API supports bearer authentication. Keep API keys off mobile clients (P4, P8) | Provision server broker and verify project, model, spend and regional availability |
| Anthropic | Claude API documents bearer credentials and developer API keys (P5) | Verify client eligibility, allowed delegation and model entitlements. Keep developer secrets server-side |
| Other AI, custom and self-hosted | No universal identity or protocol guarantee | Verify TLS, issuer, subject, rate limits, context window, streaming, cancellation and data handling |
| Productivity and storage | Provider-specific scopes and tenant policies | Verify read, draft, write, delete, revocation and account isolation independently |

**PROPOSED.** Follow native OAuth and security guidance (P6, P7). Consumer subscriptions do not establish API authorization. Show only approved methods. For each account run a minimal authenticated probe then an opt-in capability fixture. Record provider, model revision, region, modality, limits, cost source, test date and expiration. Treat undocumented behavior as unavailable.


## Primary sources reviewed 2026-12-26

- [P1 · Google Android authorization](https://developers.google.com/identity/authorization/android)
- [P2 · MSAL account modes](https://learn.microsoft.com/en-us/entra/msal/android/single-multi-account)
- [P3 · GitHub OAuth apps](https://docs.github.com/en/apps/oauth-apps/building-oauth-apps/authorizing-oauth-apps)
- [P4 · OpenAI API authentication](https://platform.openai.com/docs/api-reference/authentication)
- [P5 · Claude API overview](https://platform.claude.com/docs/en/api/overview)
- [P6 · Native OAuth RFC 8252](https://www.rfc-editor.org/rfc/rfc8252)
- [P7 · OAuth security RFC 9700](https://www.rfc-editor.org/rfc/rfc9700)
- [P8 · OpenAI key safety](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety)

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Research References](../docs/RESEARCH-REFERENCES.md)
