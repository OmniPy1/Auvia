package dev.auvia

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.location.LocationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import kotlin.coroutines.resume

internal data class Lookup(
    val thread: String,
    val question: String,
    val spoken: Boolean,
    val weather: WeatherQuery?,
    val score: ScoreQuery? = null,
    val nearby: NearbyKind? = null,
    val nativeApproval: Request? = null
)

private val webPattern = Regex("""(?i)^(?:(?:please |can you |could you )?(?:search (?:the web |online |for )?|look up |google |find (?:me )?(?:the )?latest )|.*\b(?:latest news|breaking news|today['’]?s (?:headlines|news|scores)|current score|live scores?|open now|near me|stock price|current news|game score|what time does .* close|where can i watch|who won .* (?:today|yesterday|last night))\b)""")
private val tvSchedule = Regex(
    """(?i)^(?:please )?(?:(?:tell|show) me )?(?:(?:what|which)(?:'s|s| is| (?:tv )?(?:shows?|programs?|movies?|games?) (?:are|is)) (?:currently )?(?:playing |airing )?on (?:tv|television)|(?:tv|television) (?:guide|schedule|listings))(?: currently| (?:right )?now| today| tonight)?$"""
)
internal fun isWebLookup(input: String) = input.length <= 512 && withoutLead(input).let {
    webPattern.containsMatchIn(it) || tvSchedule.matches(it) || researchCommand(it) || freshInformation(it)
}

/** Drop a search prefix so weather and Wikipedia still match “search the weather in Austin”. */
internal fun toolInput(text: String): String {
    val input = withoutLead(text)
    return input.replace(
        Regex("""(?i)^(?:(?:please |can you |could you )?(?:search (?:the web |online |for )?|look up |google |find (?:me )?(?:the )?latest ))"""),
        ""
    ).trim()
}

/** The sheet stores the stripped question. The composer still holds the original draft. */
internal fun sameAsk(draft: String, stored: String) =
    draft == stored || toolInput(draft) == stored


private const val coarse = Manifest.permission.ACCESS_COARSE_LOCATION
internal fun hasNearbyPermission(context: Context) =
    context.checkSelfPermission(coarse) == PackageManager.PERMISSION_GRANTED

internal suspend fun nearby(context: Context): WeatherPlace? {
    if (networkPolicy.offline || !hasNearbyPermission(context)) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    if (!LocationManagerCompat.isLocationEnabled(manager)) return null
    val providers = buildList {
        if (android.os.Build.VERSION.SDK_INT >= 31) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        add(LocationManager.PASSIVE_PROVIDER)
    }.filter { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) }
    // A network provider can be enabled yet fail to produce a fix. Prefer a fresh
    // cached position, then try active providers with independent time budgets.
    fun usable(location: android.location.Location?): WeatherPlace? {
        if (location == null || !hasNearbyPermission(context) || !LocationManagerCompat.isLocationEnabled(manager)) return null
        val age = (android.os.SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000
        return approximatePlace(location.latitude, location.longitude, age, location.accuracy)
    }
    providers.mapNotNull { provider ->
        try { manager.getLastKnownLocation(provider) } catch (_: SecurityException) { null }
        catch (_: IllegalArgumentException) { null }
    }.sortedByDescending { it.elapsedRealtimeNanos }.firstNotNullOfOrNull(::usable)?.let { return it }
    for (provider in providers.filter { it != LocationManager.PASSIVE_PROVIDER }) {
        val place = withTimeoutOrNull(5000L) {
            suspendCancellableCoroutine<WeatherPlace?> { cont ->
                val cancel = android.os.CancellationSignal()
                cont.invokeOnCancellation { cancel.cancel() }
                try {
                    LocationManagerCompat.getCurrentLocation(manager, provider,
                        cancel, ContextCompat.getMainExecutor(context)) { location ->
                        if (cont.isActive) cont.resume(usable(location))
                    }
                } catch (_: SecurityException) {
                    if (cont.isActive) cont.resume(null)
                } catch (_: IllegalArgumentException) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
        if (place != null) return place
    }
    return null
}

@Composable
internal fun LookupSheet(vm: AuviaModel, item: Lookup) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val weather = item.weather
    val score = item.score
    val kind = item.nearby
    var city by remember(item) { mutableStateOf(weather?.city.orEmpty()) }
    var team by remember(item) { mutableStateOf(score?.team.orEmpty()) }
    var candidates by remember(item) { mutableStateOf(emptyList<WeatherPlace>()) }
    var error by remember(item) { mutableStateOf("") }
    var alternate by remember(item) { mutableStateOf(item.nativeApproval == null || researchCommand(item.question)) }
    var finding by remember(item) { mutableStateOf(false) }
    var researchOpen by remember(item) { mutableStateOf(researchCommand(item.question)) }
    var queries by remember(item) { mutableStateOf(researchQueries(item.question)) }
    var locate by remember(item) { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) locate = true else error = if (kind != null)
            "Location was not allowed. Try a search with a city instead."
        else "Location was not allowed. Enter a city instead."
    }
    LaunchedEffect(locate, vm.foreground) {
        if (locate && vm.foreground && vm.currentLookup(item)) {
            finding = true
            try {
                val place = nearby(context)
                if (place == null) error = "No nearby location available. Check Location in phone settings."
                else if (vm.currentLookup(item) && hasNearbyPermission(context)) {
                    when {
                        kind != null -> vm.searchNearby(item, place)
                        item.spoken && vm.state.voice.voiceAutoSend -> vm.getForecast(item, place)
                        else -> candidates = listOf(place)
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Couldn’t get a location. Check Location in phone settings." }
            finally { finding = false; locate = false }
        }
    }
    fun browser() {
        if (!vm.currentLookup(item)) return
        val uri = Uri.parse("https://www.google.com/search").buildUpon().appendQueryParameter("q", item.question).build()
        try {
            openOnline { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)) }
            vm.dismiss()
        } catch (_: Exception) { error = "No browser available. Your question is still in chat." }
    }
    ActionSheet(onDismissRequest = vm::dismiss, scrollBody = true,
        title = {
            Text(when {
                kind != null -> "Nearby ${kind.label}"
                weather != null && weather.days > 1 -> "${weather.days}-day forecast"
                weather != null && weather.day == 1 -> "Tomorrow’s weather"
                weather != null -> "Today’s weather"
                (wikiTopic(item.question) ?: wikiTopic(toolInput(item.question))) != null -> "Wikipedia"
                (newsBrief(item.question) || newsBrief(toolInput(item.question))) -> "In the news"
                (hoursPlace(item.question) ?: hoursPlace(toolInput(item.question))) != null -> "Opening hours"
                score != null -> "Latest score"
                else -> "Search the web"
            })
        },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (item.nativeApproval != null && vm.nativeSearchReady) {
                    Text("Use ${item.nativeApproval.route.label} to search the web and answer directly in chat. This question and your API key go to the selected provider; no chat history or files are sent. Charges may apply.")
                    Text(item.question)
                    if (weather != null && weather.city.isNotBlank()) {
                        Text("Forecast for ${weather.city}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (weather?.city?.isBlank() == true || kind != null) {
                        OutlinedTextField(city, { city = it.take(70); candidates = emptyList(); error = "" },
                            Modifier.fillMaxWidth(), singleLine = true, enabled = !finding,
                            shape = fieldShape(), label = { Text("City for AI search") })
                    }
                    Button(enabled = !finding && ((weather?.city?.isBlank() != true && kind == null) || validCity(city.trim())),
                        onClick = { vm.searchWithModel(item, city) }) { Text("Search with selected AI") }
                    TextButton(onClick = { alternate = !alternate }) { Text(if (alternate) "Hide other lookup options" else "Other lookup options") }
                }
                if (item.nativeApproval == null || !vm.nativeSearchReady || alternate) {
                if (vm.groundedSearchReady) {
                    Text("Search the web with selected AI", style = MaterialTheme.typography.titleMedium)
                    Text("Brave Search receives this question and its search key. Retrieved excerpts and the question go only to the selected model (" +
                        (if (vm.localOnly) vm.localName else vm.state.provider.label + " · " + vm.model) + "). No prior chat, files or GPS are sent. Charges may apply.")
                    Text(item.question)
                    if (weather?.city?.isBlank() == true || kind != null) {
                        OutlinedTextField(city, { city = it.take(70); candidates = emptyList(); error = "" },
                            Modifier.fillMaxWidth(), singleLine = true, enabled = !finding,
                            shape = fieldShape(), label = { Text("City for web search") })
                    }
                    OutlinedButton(enabled = !finding && ((weather?.city?.isBlank() != true && kind == null) || validCity(city.trim())),
                        onClick = { vm.searchGrounded(item, city) }) { Text("Search and answer in chat") }
                    if (weather == null && kind == null && score == null) {
                        TextButton(onClick = { researchOpen = !researchOpen }) {
                            Text(if (researchOpen) "Hide research plan" else "Plan a deeper research report")
                        }
                        if (researchOpen) {
                            Text("Review and edit the separate queries sent to Brave. The selected model receives the question and bounded excerpts, not your chat history, files or location. Up to three search requests and one model answer may incur charges.")
                            queries.forEachIndexed { index, query ->
                                OutlinedTextField(query, { value ->
                                    queries = queries.mapIndexed { i, old -> if (i == index) value.take(512) else old }
                                }, Modifier.fillMaxWidth(), maxLines = 3, enabled = !finding,
                                    label = { Text("Search query ${index + 1}") })
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(enabled = queries.size > 2, onClick = { queries = queries.dropLast(1) }) { Text("Remove last query") }
                                TextButton(enabled = queries.size < RESEARCH_QUERY_MAX, onClick = {
                                    queries = queries + researchQueries(item.question).last()
                                }) { Text("Add query") }
                            }
                            Button(enabled = !finding && validResearchQueries(queries),
                                onClick = { vm.searchGrounded(item, "", queries.map(String::trim)) }) {
                                Text("Approve plan and research")
                            }
                        }
                    }
                    HorizontalDivider()
                }
                if (kind != null) {
                    Text("Search for ${kind.label} near you. Overpass receives the category and approximate coordinates once to look up OpenStreetMap data. No chat or key is sent.")
                    Button(enabled = !finding, onClick = {
                        error = ""
                        if (hasNearbyPermission(context)) locate = true else permission.launch(coarse)
                    }) { Text("Search with approximate location") }
                    if (finding) LinearProgressIndicator(Modifier.fillMaxWidth())
                } else if (weather == null && score == null) {
                    val topic = wikiTopic(item.question) ?: wikiTopic(toolInput(item.question))
                    val place = hoursPlace(item.question) ?: hoursPlace(toolInput(item.question))
                    if (topic != null) {
                        Text("Wikipedia receives only “$topic”. No chat, key, or account is sent. The extract is copied from the page.")
                        Button(enabled = !finding, onClick = { vm.readWiki(item) }) { Text("Read Wikipedia summary") }
                        HorizontalDivider()
                    }
                    if ((newsBrief(item.question) || newsBrief(toolInput(item.question)))) {
                        Text("English Wikipedia receives a request for today’s In the news. No chat, key, or account is sent. Headlines that are not in the response are not added.")
                        Button(enabled = !finding, onClick = { vm.readNews(item) }) { Text("Read Wikipedia news") }
                        HorizontalDivider()
                    }
                    if (place != null) {
                        Text("OpenStreetMap receives only “$place”. No chat or key is sent. If the place has no published hours, Auvia says so instead of guessing.")
                        Button(enabled = !finding, onClick = { vm.readHours(item) }) { Text("Look up published hours") }
                        HorizontalDivider()
                    }
                    Text(item.question)
                    Text("Send this question to Google in your browser. Results open outside Auvia.")
                    OutlinedButton(onClick = { browser() }) { Text("Search with Google") }
                } else if (score != null) {
                    Text("TheSportsDB receives only the team name. No chat or key is sent. If nothing is published, Auvia says so instead of inventing a score.")
                    OutlinedTextField(team, { team = it.take(60); error = "" },
                        Modifier.fillMaxWidth(), singleLine = true, enabled = !finding,
                        shape = fieldShape(), label = { Text("Team") })
                    if (team.isBlank()) Text("Enter a team. A blank question does not invent a result.")
                    Button(enabled = !finding && cleanScoreTeam(team) != null, onClick = { vm.readScore(item, team) }) {
                        Text("Look up published score")
                    }
                } else if (weather != null) {
                    Text(if (weather.city.isBlank())
                        "Open-Meteo gets the city you enter, or approximate coordinates if you allow location. No chat or API key is sent."
                    else "Open-Meteo gets the city you enter. No chat or API key is sent.")
                    if (weather.city.isBlank()) {
                        Button(enabled = !finding, onClick = {
                            error = ""
                            if (context.checkSelfPermission(coarse) == PackageManager.PERMISSION_GRANTED) locate = true
                            else permission.launch(coarse)
                        }) { Text("Use approximate location") }
                    }
                    OutlinedTextField(city, { city = it.take(70); candidates = emptyList(); error = "" },
                        Modifier.fillMaxWidth(), singleLine = true, enabled = !finding,
                        shape = fieldShape(), label = { Text("City or ZIP code") })
                    OutlinedButton(enabled = !finding && city.trim().length >= 2, onClick = {
                        finding = true
                        error = ""
                        candidates = emptyList()
                        scope.launch {
                            try {
                                val places = Weather.places(city)
                                if (vm.currentLookup(item)) {
                                    when (places.size) {
                                        0 -> error = "No match. Try just the city name or ZIP."
                                        else -> candidates = places
                                    }
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (_: IllegalArgumentException) { error = "Enter just a city, city and state, or ZIP code." }
                            catch (_: Exception) { error = "Couldn’t search cities. Check your connection." }
                            finally { finding = false }
                        }
                    }) { Text("Find city") }
                    if (finding) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (candidates.isNotEmpty()) {
                        Text("Confirm a place to send its coordinates to Open-Meteo once.")
                        if (!vm.temporary && weather.day == 0 && weather.days == 1 && weather.city.isNotBlank()) {
                            Text("This city and today’s forecast will appear on your widget. Clear them in Activity.")
                        }
                    }
                    candidates.forEach { place ->
                        TextButton(enabled = !finding, onClick = { vm.getForecast(item, place) }) { Text(place.label) }
                    }
                }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = {
            TextButton(enabled = !finding, onClick = { vm.askWithoutLookup(item) }) { Text("Ask model instead") }
        }, dismissButton = { TextButton(onClick = vm::dismiss) { Text("Cancel") } })
}
