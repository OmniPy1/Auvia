package dev.auvia

import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.*

internal fun probeRequest(route: Route, origin: String, model: String) =
    Request(route, origin, model, "Reply with exactly OK and nothing else.")

@Composable
internal fun ProviderCheck(vm: AuviaModel, route: Route, host: String, model: String, enabled: Boolean) {
    key(route, host, model, vm.hasKey, vm.webReady) {
        val scope = rememberCoroutineScope()
        var review by remember { mutableStateOf(false) }
        var work by remember { mutableStateOf<Job?>(null) }
        var result by remember { mutableStateOf("") }
        val request = probeRequest(route, host, model)
        val blocked = route.direct && vm.state.freeOnly
        val allowed = enabled && vm.foreground && !blocked && request.authorized(false, request)
        LaunchedEffect(vm.foreground, blocked) {
            if (!vm.foreground || blocked) {
                review = false
                work?.cancel()
            }
        }
        if (LiveTarget(route, host, model).native) {
            Text("Test this audio model from Live.", style = MaterialTheme.typography.bodySmall)
        } else {
            if (work == null) TextButton(enabled = allowed, onClick = { review = true }) { Text("Test model") }
            else TextButton(onClick = { work?.cancel() }) { Text("Cancel test") }
            if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodySmall)
            if (review) ActionSheet(onDismissRequest = { review = false }, scrollBody = true,
                title = { Text("Test $model?") }, text = {
                    Text("Send once to $host using $model. API charges may apply. No history, files or private notes. " +
                        (if (route == Route.OPENROUTER) "OpenRouter forwards this to an inference provider. " else "") +
                        "\n\n" + request.prompt)
                }, confirmButton = {
                    Button(enabled = allowed && work == null, onClick = {
                        review = false
                        result = "Waiting for the model…"
                        val job = scope.launch(start = CoroutineStart.LAZY) {
                            try {
                                result = if (vm.checkProvider(request)) "Model returned OK."
                                    else "Model answered with unexpected text."
                            } catch (e: CancellationException) {
                                result = "Cancelled. The provider may already have received the test."
                                throw e
                            } catch (e: HttpFailure) {
                                result = when (e.code) {
                                    401, 403 -> "Access denied. Check the key and model permissions."
                                    429 -> "Rate limit or quota reached."
                                    else -> "Provider returned HTTP ${e.code}."
                                }
                            } catch (_: Exception) {
                                result = "Test incomplete. Check the model, connection and access."
                            } finally { work = null }
                        }
                        work = job
                        job.start()
                    }) { Text("Send test once") }
                }, dismissButton = { TextButton(onClick = { review = false }) { Text("Cancel") } })
        }
    }
}
