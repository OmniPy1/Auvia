# Identity, authentication and account isolation

**PROPOSED · NOT IMPLEMENTED**

**Purpose** · Let a person connect real provider accounts and tell exactly which one will act.

## Connection lifecycle

Distinguish the Auvia principal, workspace, provider connection and persona. A local workspace can use local models. It confers no provider privileges. A connection key binds workspace, issuer, tenant if present, stable provider subject or validated service principal, audience and local connection ID. Display names and email addresses are editable labels. Two accounts with the same label remain separate. If identity cannot be verified, label the endpoint credential explicitly and disable operations requiring a verified user.

Connect from an explicit provider and purpose. Prefer a documented native flow with external user agent and authorization code plus PKCE where applicable. Validate redirect ownership, pending state, issuer, nonce where applicable, expiry, intended audience and granted scopes. Use a backend for confidential exchanges. Store only the validated binding and an opaque grant handle on the client when brokering. On denial keep existing grants unchanged. A successful sign-in does not imply access to files, calendars or inference.

Switch by covering old content, cancelling observers, dropping transient search, image, voice and clipboard suggestions and unlocking the target partition. Key caches, indexes, queues, per-origin cookies, notifications and analytics by ownership. Background jobs stay pinned to their original grant. Re-check identity on reconnect. A changed subject starts a new connection. Never attach it to an old job. Require an explicit scoped transfer with source and destination approval for intentional sharing.

## Credential Lifecycle Manager

Issue the narrowest grant, store expiry and version, renew under a single-flight lock and rotate by compare-and-swap. Discard a late refresh if the grant epoch changed. Android Keystore protects wrapping keys for eligible local secrets. Check hardware capabilities and lock requirements. Keep provider server secrets in a backend vault. Bind short-lived worker credentials to task, scope and audience. On invalidation prompt for fresh sign-in. Never export secrets into prompts, crash logs, APKs or sync.

On disconnect mark denied locally, block new local work, invalidate leases at the authority, queue remote revocation when supported, close streams and purge credentials after safe revocation handoff. Show provider-side steps and pending status if unreachable. A disconnected phone cannot confirm a cloud stop. Offer separate choices for deleting imported data and closing the Auvia account.

## F03 · Provider authentication

**APPROVED REQUIREMENT** · Connect Google, Microsoft, GitHub, OpenAI, Anthropic, other AI services, storage, productivity, custom and self-hosted endpoints through supported methods.

**PROPOSED** · Phase 03

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Connection registry owns validated external IDs and depends on the provider matrix and broker. |
| Permission and boundary | Only documented grants or supported API credentials. Never capture provider passwords or reuse consumer cookies. |
| Offline and failure handling | Local use remains available. Expired grants pause dependent requests without switching accounts. |
| Performance | Cache nonsecret capability metadata with a short expiry. |
| Test and acceptance gate | Cancel login, replay a callback and change issuer. None creates a grant. A sanctioned sandbox call must prove each supported connection. |
| RESEARCH REQUIRED | Which production clients, scopes and regions receive provider approval? |

## F04 · Multi-account switching

**APPROVED REQUIREMENT** · Add several accounts per provider where permitted and select one per operation.

**PROPOSED** · Phase 03

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Session controller partitions navigation, DB, jobs and cache by workspace and connection. |
| Permission and boundary | Require unlock on protected switches. Never use a provider-wide default for an existing job. |
| Offline and failure handling | Only show unlocked account data locally. Close the previous screen if unlock fails. |
| Performance | Detach old flows before binding new ones. Avoid loading both full histories. |
| Test and acceptance gate | Switch A to B while A streams, then follow an A notification. B receives zero A content and A is never redirected to B. |
| RESEARCH REQUIRED | Which providers restrict simultaneous sessions or managed-device accounts? |

## F05 · Credential Lifecycle Manager

**APPROVED REQUIREMENT** · Inspect scopes, rotate, revoke and reconnect without confusing identities.

**PROPOSED** · Phase 03

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Vault owns encrypted grants. Registry stores handles and depends on issuer revocation support. |
| Permission and boundary | Policy checks epoch at dispatch. Refresh cannot expand scope without consent. |
| Offline and failure handling | Deny locally on disconnect and expose outstanding remote revocations until acknowledged. |
| Performance | Serialize concurrent refreshes per grant and back off throttling. |
| Test and acceptance gate | Race expiry, revoke and refresh. No stale grant becomes usable and a changed subject cannot resume old work. |
| RESEARCH REQUIRED | Which issuers support revocation receipts and rotating refresh tokens? |

## F06 · Account Access Timeline

**APPROVED REQUIREMENT** · Review which account a device, agent or connector used and disconnect it.

**PROPOSED** · Phase 03

| Contract | Design and review criteria |
| --- | --- |
| Owner and dependencies | Audit store owns redacted sign-in, grant, read, write and revocation events linked to consent IDs. |
| Permission and boundary | Only the authenticated owner can filter or export. Mask subjects on lock screens. |
| Offline and failure handling | Show cached history with last sync time and flag gaps after reconnect. |
| Performance | Index by account and time. Page exports and enforce retention. |
| Test and acceptance gate | Interleave two same-name accounts and compare exports. Every row maps to one connection and no tokens appear. |
| RESEARCH REQUIRED | What history duration balances incident review and minimization? |

---

[Blueprint](../docs/MASTER-BLUEPRINT.md) · [Inventory](../docs/COMPLETE-FEATURE-INVENTORY.md) · [Security And Privacy](SECURITY-AND-PRIVACY.md) · [Data Governance](DATA-GOVERNANCE.md) · [Model And Provider Compatibility](../research/MODEL-AND-PROVIDER-COMPATIBILITY.md)
