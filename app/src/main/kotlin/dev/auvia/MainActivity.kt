package dev.auvia

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFC2B3DC))) {
                Surface(Modifier.fillMaxSize()) {
                    val engine = remember { Engines() }
                    val scope = rememberCoroutineScope()
                    var message by remember { mutableStateOf("") }
                    var result by remember { mutableStateOf("") }
                    var busy by remember { mutableStateOf(false) }
                    Column(Modifier.safeDrawingPadding().padding(24.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("Auvia", style = MaterialTheme.typography.displayMedium)
                        Text("Your AI. Your models. Your rules.")
                        OutlinedTextField(message, { message = it.take(12000) }, label = { Text("Ask Gemini Nano on this device") })
                        Button(enabled = !busy && message.isNotBlank(), onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    result = engine.infer(Request(Route.DEVICE, "", "", message), true, null)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    result = "On-device generation unavailable. Check Gemini Nano support and model readiness."
                                } finally { busy = false }
                            }
                        }) { Text("Ask on device") }
                        if (busy) LinearProgressIndicator()
                        Text(result)
                    }
                }
            }
        }
    }
}
