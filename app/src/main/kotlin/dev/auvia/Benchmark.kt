package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.concurrent.CancellationException

internal data class BenchmarkCase(val title: String, val prompt: String, val expected: String)

// Version the suite whenever any prompt, expected answer, or scoring rule changes.
internal val deviceSuite = listOf(
    BenchmarkCase("Arithmetic", "Calculate 17 * 6 + 9. Reply with only the decimal integer.", "111"),
    BenchmarkCase("Ordering", "Ava finishes before Ben. Cy finishes after Ben. Who finishes second? Reply with only the name as spelled.", "Ben"),
    BenchmarkCase("Extraction", "Read this record: ID=AY2, ZONE=L4, TAG=K8. Return just the value of ZONE, preserving case.", "L4"),
    BenchmarkCase("Code reading", "In Kotlin, what does listOf(3, 7, 9).filter { it > 5 }.sum() return? Reply with only the integer.", "16")
)

internal data class Measurement(val test: BenchmarkCase, val reply: String, val durationMs: Long) {
    val passed: Boolean get() = reply.trim() == test.expected
}

class BenchmarkSession(private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    var running by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    internal var results by mutableStateOf<List<Measurement>>(emptyList())
        private set
    internal var previous by mutableStateOf<List<Measurement>>(emptyList())
        private set

    fun clear() {
        if (running) return
        previous = emptyList()
        results = emptyList()
        status = ""
    }

    // Owned by the ViewModel's main-thread job. Only finished requests have a measurement.
    suspend fun run(generate: suspend (String) -> String) {
        check(!running)
        if (results.size == deviceSuite.size) previous = results
        results = emptyList()
        running = true
        try {
            deviceSuite.forEachIndexed { i, test ->
                currentCoroutineContext().ensureActive()
                status = "Running " + (i + 1) + " of " + deviceSuite.size + " · " + test.title
                val started = now()
                val answer = generate(test.prompt)
                val elapsed = now() - started
                currentCoroutineContext().ensureActive()
                check(answer.isNotBlank() && answer.length <= 64000 && elapsed >= 0)
                results = results + Measurement(test, answer, elapsed)
            }
            status = "Run complete"
        } catch (e: CancellationException) {
            status = "Stopped or timed out. No score for this run."
            throw e
        } catch (e: Exception) {
            status = "Incomplete. Check model availability and try again."
            throw e
        } finally {
            running = false
        }
    }
}

internal fun benchmarkMedianMs(rows: List<Measurement>): Long? {
    val sorted = rows.map { it.durationMs }.sorted()
    if (sorted.isEmpty()) return null
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[middle]
        else sorted[middle - 1] + (sorted[middle] - sorted[middle - 1]) / 2
}

private fun score(rows: List<Measurement>) =
    rows.count { it.passed }.toString() + "/" + rows.size + " exact · " +
        rows.sumOf { it.durationMs } + " ms total · " + benchmarkMedianMs(rows) + " ms median request"

@Composable
internal fun BenchmarkControls(vm: AuviaModel) {
    val session = vm.benchmark
    val ready = vm.localOnly && !vm.state.autoLocalModel && vm.localStatus == "Ready"
    val allowed = ready && !vm.busy && !vm.probing && !vm.listing && !vm.importing &&
        !vm.voice.capturing && !session.running
    var preview by remember { mutableStateOf(false) }
    Text("Model benchmark", style = MaterialTheme.typography.titleLarge)
    Text(vm.localName + " · Suite 1 · Four synthetic prompts on this device. No chats, notes or role instructions are used.")
    if (!ready) Text("Select one manual on-device model and check its availability under Models first.")
    if (session.running) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(onClick = vm::stop) { Text("Stop benchmark") }
    } else {
        OutlinedButton(enabled = allowed, onClick = { preview = true }) { Text("Review benchmark") }
    }
    if (preview) {
        ActionSheet(onDismissRequest = { preview = false },
            title = { Text("Run four local requests?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Up to three minutes. Each case receives its prompt only. Expected answers stay outside the model input.")
                    deviceSuite.forEach { test ->
                        Text(test.title, color = MaterialTheme.colorScheme.primary)
                        Text(test.prompt)
                        Text("Expected · " + test.expected)
                    }
                }
            },
            confirmButton = { TextButton(enabled = allowed, onClick = {
                preview = false
                vm.startBenchmark()
            }) { Text("Run once") } },
            dismissButton = { TextButton(onClick = { preview = false }) { Text("Cancel") } })
    }
    if (session.status.isNotEmpty()) Text(session.status)
    val rows = session.results
    if (rows.size == deviceSuite.size) Text("Current · " + score(rows))
    if (session.previous.isNotEmpty()) Text("Last complete run · " + score(session.previous))
    if (rows.isNotEmpty() || session.previous.isNotEmpty()) {
        Text("One point for a case-sensitive exact match after trimming outer whitespace. Time includes local model startup if needed. Results can vary with device load and model updates. This small sample cannot estimate general accuracy or safety.")
        rows.forEachIndexed { i, row ->
            Text(row.test.title + " · " + (if (row.passed) "Match" else "Mismatch") + " · " + row.durationMs + " ms",
                style = MaterialTheme.typography.titleMedium)
            Text("Expected · " + row.test.expected)
            SelectionContainer { Text(row.reply) }
            session.previous.getOrNull(i)?.let { prior ->
                Text("Previous · " + (if (prior.passed) "Match" else "Mismatch") + " · " + prior.durationMs + " ms")
            }
        }
        Text("Results are kept in memory only.")
        TextButton(onClick = session::clear, enabled = !session.running) { Text("Clear benchmark results") }
    }
}
