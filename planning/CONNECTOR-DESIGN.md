# Connector registry design (scaffolding)

**Status:** Design only. No OAuth client secrets, no live provider calls, no MCP transport yet.

## Goals from directive

- Searchable directory of connectors (built-in, custom, experimental).
- Tool schemas exposed to compatible models.
- Explicit approval before any write/send/delete.
- Least-privilege scopes, Keystore-backed tokens, audit trail, revocation.
- Priority: Google Drive, Gmail, Calendar, GitHub (read-only already exists).

## Proposed structure (future code)

```kotlin
sealed class ConnectorStatus { object Disconnected; object Connected; data class Error(val msg: String) }
data class Connector(
    val id: String,
    val name: String,
    val category: String,
    val scopes: List<String>,
    val status: ConnectorStatus,
    val tools: List<ToolSchema>
)
interface ToolExecutor {
    suspend fun execute(tool: String, args: JsonObject, approval: ApprovalToken): ToolResult
}
```

## Safe next steps that do not require credentials

1. Add a static registry of known connectors with capability descriptions and required scopes.
2. Surface a read-only "Connectors" section in Studio that lists status (currently only GitHub is partially wired).
3. Add a consent sheet pattern that must be shown before any future tool call that has side effects.
4. Document MCP discovery endpoint format and tool schema JSON.

## Blocked until owner approval

- Registering OAuth redirect URIs and client IDs.
- Storing refresh tokens.
- Live tests against real accounts.

Existing GitHubAccounts.kt can serve as the pattern for future read-only connectors.
