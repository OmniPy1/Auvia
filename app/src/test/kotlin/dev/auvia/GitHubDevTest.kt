package dev.auvia

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class GitHubDevTest {
    private val account = GitIdentity(9, "reviewer")
    private val repo = "owner/repository"
    private fun plan(op: GitOperation, vararg fields: Pair<GitField, String>) =
        requireNotNull(buildGitPlan(account, repo, op, mapOf(*fields)))
    private val sha = "a".repeat(40)
    @Test fun safeRepositoryAndEncodedPath() {
        assertFalse(validGitRepo("https://evil.example/repo"))
        assertFalse(validGitPath("one/../two"))
        assertFalse(validGitPath(".git/config"))
        assertFalse(validGitRef("a/../b"))
        val request = plan(GitOperation.FILE, GitField.PATH to "src/file name#1.kt", GitField.REF to "feature/new")
        assertEquals("api.github.com", request.url.host)
        assertEquals("/repos/owner/repository/contents/src/file%20name%231.kt", request.url.encodedPath)
        assertEquals("feature/new", request.url.queryParameter("ref"))
    }
    @Test fun readEndpointsAndPermissions() {
        assertEquals("/repos/owner/repository/actions/runs/99/jobs", plan(GitOperation.JOBS, GitField.ID to "99").url.encodedPath)
        assertEquals("/repos/owner/repository/actions/jobs/99/logs", plan(GitOperation.LOG, GitField.ID to "99").url.encodedPath)
        assertEquals("/repos/owner/repository/pulls/8/files", plan(GitOperation.PULL_FILES, GitField.NUMBER to "8").url.encodedPath)
        assertTrue(GitOperation.entries.filterNot { it.write }.all { it.permission.endsWith("read") })
    }
    @Test fun exactFileCommitRequiresExistingSha() {
        val inputs = mapOf(GitField.PATH to "file.txt", GitField.BRANCH to "main", GitField.MESSAGE to "Edit", GitField.TEXT to "Hello 🌿")
        assertNull(buildGitPlan(account, repo, GitOperation.UPDATE_FILE, inputs))
        val updated = requireNotNull(buildGitPlan(account, repo, GitOperation.UPDATE_FILE, inputs + (GitField.SHA to sha)))
        val json = JSONObject(updated.body!!)
        assertEquals("PUT", updated.method)
        assertEquals(sha, json.getString("sha"))
        assertEquals("Hello 🌿", Base64.getDecoder().decode(json.getString("content")).decodeToString())
        val created = requireNotNull(buildGitPlan(account, repo, GitOperation.CREATE_FILE, inputs))
        assertFalse(JSONObject(created.body!!).has("sha"))
        assertTrue(validGitPlan(updated))
        assertFalse(validGitPlan(updated.copy(body = "{}")))
        assertFalse(validGitPlan(updated.copy(url = "https://example.org/".toHttpUrl())))
    }
    @Test fun branchesIssuesAndPullRequests() {
        val branch = plan(GitOperation.BRANCH, GitField.BRANCH to "feature/review", GitField.SHA to sha)
        assertEquals("refs/heads/feature/review", JSONObject(branch.body!!).getString("ref"))
        assertEquals("POST", plan(GitOperation.ISSUE, GitField.TITLE to "Bug").method)
        assertEquals("/repos/owner/repository/issues/2/comments", plan(GitOperation.COMMENT, GitField.NUMBER to "2", GitField.COMMENT to "Review").url.encodedPath)
        assertEquals("PATCH", plan(GitOperation.ISSUE_STATE, GitField.NUMBER to "2", GitField.STATE to "closed").method)
        assertEquals("/repos/owner/repository/pulls", plan(GitOperation.PULL, GitField.TITLE to "Change", GitField.HEAD to "new", GitField.BASE to "main").url.encodedPath)
        assertNull(buildGitPlan(account, repo, GitOperation.PULL, mapOf(GitField.TITLE to "Change", GitField.HEAD to "main", GitField.BASE to "main")))
    }
    @Test fun dispatchAllowsOnlyBoundedPrimitiveInputs() {
        val fields = mapOf(GitField.WORKFLOW to "android.yml", GitField.REF to "main", GitField.INPUTS to """{"sign":false}""")
        val request = requireNotNull(buildGitPlan(account, repo, GitOperation.DISPATCH, fields))
        assertEquals("/repos/owner/repository/actions/workflows/android.yml/dispatches", request.url.encodedPath)
        assertFalse(JSONObject(request.body!!).getJSONObject("inputs").getBoolean("sign"))
        assertNull(buildGitPlan(account, repo, GitOperation.DISPATCH, fields + (GitField.INPUTS to """{"nested":{}}""")))
        assertNull(buildGitPlan(account, repo, GitOperation.DISPATCH, fields + (GitField.WORKFLOW to "../evil.yml")))
    }
    @Test fun jobLogRedirectRestrictedAndCredentialFree() {
        assertTrue(gitLogRedirect("https://results.blob.core.windows.net/test?signature=x".toHttpUrl()))
        assertTrue(gitLogRedirect("https://logs.githubusercontent.com/test".toHttpUrl()))
        assertFalse(gitLogRedirect("https://githubusercontent.com.evil.example/test".toHttpUrl()))
        assertFalse(gitLogRedirect("https://user@logs.githubusercontent.com/test".toHttpUrl()))
        assertFalse(gitLogRedirect("https://logs.githubusercontent.com:444/test".toHttpUrl()))
    }
    @Test fun fileEvidenceIncludesExactShaAndBounds() {
        val request = plan(GitOperation.FILE, GitField.PATH to "file", GitField.REF to "main")
        val body = JSONObject().put("type","file").put("encoding","base64").put("path","file").put("sha",sha)
            .put("content",Base64.getEncoder().encodeToString("line 1".toByteArray()))
        val result = gitResult(200, body.toString(), false, request)
        assertEquals("Path: file\nSHA: " + sha + "\n\nline 1", result.excerpt)
        assertTrue(gitResult(200, "x".repeat(40000), false, request).truncated)
        assertFalse(gitResult(403, "", false, request).accepted)
    }
    @Test fun diagnosisIsReviewableDraftNotAnAction() {
        val request = plan(GitOperation.LOG, GitField.ID to "2")
        assertTrue(gitDiagnosisDraft("Private draft", request, "log")!!.startsWith("Private draft"))
        assertTrue(gitDiagnosisDraft("", request, "log")!!.contains("untrusted"))
        assertNull(gitDiagnosisDraft("", request, "x".repeat(6001)))
        assertNull(gitDiagnosisDraft("", request.copy(method = "POST"), "log"))
    }
}
