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
import kotlin.math.round

internal data class Lookup(
    val thread: String,
    val question: String,
    val spoken: Boolean,
    val weather: WeatherQuery?,
    val score: ScoreQuery? = null
)

private val webPattern = Regex("""(?i)^(?:(?:please |can you |could you )?(?:search (?:the web |online |for )?|look up |google |find (?:me )?(?:the )?latest )|.*\b(?:latest news|breaking news|today['’]?s (?:headlines|news|scores)|current score|live scores?|open now|near me|stock price|current news|game score|what time does .* close|where can i watch|who won .* (?:today|yesterday|last night))\b)""")
internal fun isWebLookup(input: String) = input.length <= 512 && webPattern.containsMatchIn(withoutLead(input))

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
private suspend fun nearby(context: Context): WeatherPlace? {
    if (context.checkSelfPermission(coarse) != PackageManager.PERMISSION_GRANTED) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    if (!manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return null
    return withTimeoutOrNull(9000L) {
        suspendCancellableCoroutine<WeatherPlace?> { cont ->
            val cancel = android.os.CancellationSignal()
            cont.invokeOnCancellation { cancel.cancel() }
            LocationManagerCompat.getCurrentLocation(manager, LocationManager.NETWORK_PROVIDER,
                cancel, ContextCompat.getMainExecutor(context)) { location ->
                if (cont.isActive) cont.resume(location?.let {
                    WeatherPlace("Nearby", round(it.latitude * 100) / 100, round(it.longitude * 100) / 100)
                })
            }
        }
    }
}

@Composable
internal fun LookupSheet(vm: AuviaModel, item: Lookup) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val weather = item.weather
    val score = item.score
    var city by remember(item) { mutableStateOf(weather?.city.orEmpty()) }
    var team by remember(item) { mutableStateOf(score?.team.orEmpty()) }
    var candidates by remember(item) { mutableStateOf(emptyList<WeatherPlace>()) }
    var error by remember(item) { mutableStateOf("") }
    var finding by remember(item) { mutableStateOf(false) }
    var locate by remember(item) { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) locate = true else error = "Location was not allowed. Enter a city instead."
    }
    LaunchedEffect(locate, vm.foreground) {
        if (locate && vm.foreground && vm.currentLookup(item)) {
            finding = true
            try {
                val place = nearby(context)
                if (place == null) error = "No nearby location available. Enter a city instead."
                else vm.getForecast(item, place)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Couldn’t get a location. Enter a city instead." }
            finally { finding = false; locate = false }
        }
    }
    fun browser() {
        if (!vm.currentLookup(item)) return
        val uri = Uri.parse("https://www.google.com/search").buildUpon().appendQueryParameter("q", item.question).build()
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
            vm.dismiss()
        } catch (_: Exception) { error = "No browser available. Your question is still in chat." }
    }
    ActionSheet(onDismissRequest = vm::dismiss, scrollBody = true,
        title = {
            Text(when {
                weather != null && weather.day == 1 -> "Tomorrow’s weather"
                weather != null -> "Today’s weather"
                wikiTopic(item.question) != null -> "Wikipedia"
                newsBrief(item.question) -> "In the news"
                hoursPlace(item.question) != null -> "Opening hours"
                score != null -> "Latest score"
                else -> "Search the web"
            })
        },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (weather == null && score == null) {
                    val topic = wikiTopic(item.question)
                    val place = hoursPlace(item.question)
                    if (topic != null) {
                        Text("Wikipedia receives only “$topic”. No chat, key, or account is sent. The extract is copied from the page.")
                        Button(enabled = !finding, onClick = { vm.readWiki(item) }) { Text("Read Wikipedia summary") }
                        HorizontalDivider()
                    }
                    if (newsBrief(item.question)) {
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
                    val offer = vm.offers.find { it.id == vm.model }
                    if (!vm.localOnly && vm.hasKey && vm.state.provider == Route.ROUTER) {
                        when {
                            vm.state.freeOnly -> Text("Web answers are disabled by the free-only setting.")
                            offer == null -> Text("Refresh your models in Online before using a paid web answer.")
                            !offer.supportsSearch() -> Text("Choose a model marked Web tools for an in-chat search.")
                            else -> {
                                Text(offer.name, style = MaterialTheme.typography.titleMedium)
                                Text(offer.rates)
                                Text("Only this question goes to OpenRouter and its provider. A derived search can go to Perplexity. One paid search requested plus model charges, even for free text models. Check your key limit.")
                                Button(enabled = !vm.listing && !vm.keyBusy, onClick = { vm.searchWeb(item, offer) }) {
                                    Text("Approve paid web answer")
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                    Text("Open the question in Google instead. Results open outside Auvia.")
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
                                        1 -> vm.getForecast(item, places.first())
                                        else -> candidates = places
                                    }
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (_: IllegalArgumentException) { error = "Enter just a city, city and state, or ZIP code." }
                            catch (_: Exception) { error = "Couldn’t search cities. Check your connection." }
                            finally { finding = false }
                        }
                    }) { Text("Get forecast") }
                    if (finding) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (candidates.isNotEmpty()) Text("Which place?")
                    candidates.forEach { place ->
                        TextButton(enabled = !finding, onClick = { vm.getForecast(item, place) }) { Text(place.label) }
                    }
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = {
            TextButton(enabled = !finding, onClick = { vm.askWithoutLookup(item) }) { Text("Ask model instead") }
        }, dismissButton = { TextButton(onClick = vm::dismiss) { Text("Cancel") } })
}
