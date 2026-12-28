package dev.auvia

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import org.json.JSONObject

internal enum class Tier(val title: String) { FREE("Free"), PAID("Paid"), ALL("All") }

internal data class Offer(
    val id: String, val name: String, val input: BigDecimal, val output: BigDecimal,
    val fee: BigDecimal, val context: Int, val uncensored: Boolean, val about: String, val controls: List<String>
) {
    val free get() = input.signum() == 0 && output.signum() == 0 && fee.signum() == 0
    val rates get() = if (free) "Free · listed text rates are zero" else
        "Paid · USD per 1M tokens · " + input.toPlainString() + " in / " + output.toPlainString() + " out" +
            if (fee.signum() > 0) " · USD " + fee.toPlainString() + " per request" else ""

    fun routing() = JSONObject().put("allow_fallbacks", false).put("max_price",
        JSONObject().put("prompt",input).put("completion",output).put("request",fee))
}

internal fun taggedModel(value: String): Boolean =
    Regex("""(?i)\buncensored\b|abliterated|dolphin-(llama3|phi|mistral|mixtral)""").containsMatchIn(value.replace('_','-'))

private fun price(value: Any?): BigDecimal? {
    val raw = value?.toString() ?: return null
    if (raw.length > 32) return null
    return raw.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 && it.scale() in -6..24 && it.precision() <= 20 }
}
internal fun catalog(raw: String): List<Offer> {
    val rows = JSONObject(raw).getJSONArray("data")
    require(rows.length() <= 5000)
    val valid = Regex("[a-zA-Z0-9._:/~-]{1,128}")
    return (0 until rows.length()).mapNotNull { i ->
        val row = rows.optJSONObject(i) ?: return@mapNotNull null
        val id = row.opt("id") as? String ?: return@mapNotNull null
        if (!valid.matches(id) || id.startsWith("openrouter/auto")) return@mapNotNull null
        if (id.endsWith(":batch")) return@mapNotNull null
        val endpoints = row.optJSONArray("endpoints")
        if (endpoints != null && (0 until endpoints.length()).none {
                endpoints.optString(it) == Route.ROUTER.chatPath
            }) return@mapNotNull null
        val arch = row.optJSONObject("architecture") ?: return@mapNotNull null
        for (key in listOf("input_modalities","output_modalities")) {
            val modes = arch.optJSONArray(key) ?: return@mapNotNull null
            if ((0 until modes.length()).none { modes.optString(it) == "text" }) return@mapNotNull null
        }
        val p = row.optJSONObject("pricing") ?: return@mapNotNull null
        val input = price(p.opt("prompt")) ?: return@mapNotNull null
        val output = price(p.opt("completion")) ?: return@mapNotNull null
        val fee = if (p.isNull("request")) BigDecimal.ZERO else price(p.opt("request")) ?: return@mapNotNull null
        val name = row.optString("name", id).take(120)
        val offer = Offer(id, name, input.movePointRight(6).stripTrailingZeros(),
            output.movePointRight(6).stripTrailingZeros(), fee, row.optInt("context_length",0),
            taggedModel(id + " " + name + " " + row.optString("description").take(4096)),
            row.optString("description").take(1200),
            row.optJSONArray("supported_parameters")?.let { list ->
                List(minOf(list.length(),40)) { list.optString(it).take(64) }
            }.orEmpty())
        if (id.endsWith(":free") && !offer.free) return@mapNotNull null
        offer
    }.distinctBy { it.id }.sortedBy { it.id }
}

internal fun List<Offer>.matching(tier: Tier, query: String, group: Listing) = filter {
    (tier == Tier.ALL || (tier == Tier.FREE) == it.free) && group.includes(it.uncensored) &&
        (it.id.contains(query.trim(),true) || it.name.contains(query.trim(),true))
}

internal fun validRouterKey(value: String) = value.length in 20..512 &&
    value.startsWith("sk-or-") && value.all { it.code in 33..126 }

@Composable
internal fun RouterMarket(vm: AuviaModel, chat: () -> Unit, voice: () -> Unit) {
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    val enabled = !vm.busy && !vm.listing && !vm.keyBusy
    var key by remember { mutableStateOf("") }
    var pinned by remember { mutableStateOf(false) }
    var tools by remember { mutableStateOf(false) }
    val prefs = vm.state
    var query by remember { mutableStateOf("") }
    var tier by remember { mutableStateOf(Tier.ALL) }
    var group by remember { mutableStateOf(Listing.ALL) }
    var count by remember { mutableIntStateOf(8) }
    Text("OpenRouter", style = MaterialTheme.typography.titleLarge)
    if (vm.hasKey) {
        Text("Key saved on this device · Free and paid models")
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Button(enabled = enabled, onClick = vm::discoverForAccount) { Text("Refresh my models") }
            TextButton(enabled = enabled, onClick = { vm.saveKey("") }) { Text("Remove key") }
        }
    } else {
        Text("One key for many AIs. Set a spending limit when creating your key. Even free models require a key.")
        TextButton(enabled = enabled, onClick = {
            runCatching { links.openUri("https://openrouter.ai/settings/keys") }
                .onFailure { vm.notice = "Open openrouter.ai/settings/keys in your browser." }
        }) { Text("Get an OpenRouter key") }
        OutlinedTextField(key, { key = it.trim().take(513) }, Modifier.fillMaxWidth(), singleLine = true,
            shape = fieldShape(), label = { Text("OpenRouter API key") }, enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation())
        Text("Auvia checks the key with OpenRouter, saves it encrypted here and loads your models. No chat is sent.",
            style = MaterialTheme.typography.bodySmall)
        Button(enabled = enabled && key.isNotBlank(), onClick = { vm.saveKey(key); key = "" }) { Text("Connect and load models") }
        TextButton(enabled = enabled, onClick = vm::discover) { Text("Browse without a key") }
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Free listings only", style = MaterialTheme.typography.titleMedium)
            Text("Blocks paid text listings and paid web answers. Check your provider spending limit too.",
                style = MaterialTheme.typography.bodySmall)
        }
        Switch(prefs.freeOnly, { value ->
            vm.dismiss()
            tier = if (value) Tier.FREE else Tier.ALL
            vm.update(vm.state.copy(freeOnly = value))
        }, enabled = enabled)
    }
    if (vm.listing || vm.keyBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
    val selected = vm.offers.find { it.id == vm.model }
    if (vm.hasKey && vm.model.isNotBlank() && (selected != null || vm.offers.isEmpty())) {
        Text(selected?.name ?: vm.model, style = MaterialTheme.typography.titleMedium)
        Text(selected?.rates ?: "Rates will be checked before sending.")
        Button(enabled = enabled && (selected?.allowed(prefs.freeOnly) != false), onClick = chat) { Text("Chat with this model") }
        var details by remember(vm.model) { mutableStateOf(false) }
        TextButton(onClick = { details = !details }) { Text(if (details) "Hide details" else "Model details and voice") }
        if (details) ModelGuide(vm, voice)
    }
    if (vm.offers.isEmpty()) return
    val freeCount = vm.offers.count { it.free }
    Text((if (vm.accountCatalog) "My models" else "Public catalog") + " · " + freeCount + " free · " + (vm.offers.size - freeCount) + " paid")
    Text("Prices cover listed text rates. Availability and other fees can vary.",style = MaterialTheme.typography.bodySmall)
    SearchPill(query, { query = it.take(100); count = 8 }, "Find a model or publisher")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(pinned, { pinned = !pinned; count = 8 }, label = { Text("Favorites") })
        FilterChip(tools, { tools = !tools; count = 8 }, label = { Text("Web tools") })
        if (!prefs.freeOnly) Tier.entries.forEach { t ->
            FilterChip(tier == t, {
                tier = t
                count = 8

            }, enabled = enabled, label = { Text(t.title) })
        }
    }
    val families = remember(vm.offers) {
        vm.offers.map { it.id.substringBefore('/') }.distinct().sorted()
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        families.forEach { family ->
            val term = family + "/"
            FilterChip(query == term, {
                query = if (query == term) "" else term
                count = 8
            }, label = { Text(family) })
        }
    }
    ListingFilter(group) { group = it; count = 8 }
    val matches = remember(vm.offers,query,tier,group,prefs.favorites,prefs.freeOnly,pinned,tools) {
        vm.offers.matching(if (prefs.freeOnly) Tier.FREE else tier,query,group).filter {
            (!pinned || it.id in prefs.favorites) && (!tools || it.supportsSearch())
        }.sortedByDescending { it.id in prefs.favorites }
    }
    Text(matches.size.toString() + " matches · tap a model to chat")
    matches.take(count).forEach { offer ->
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().softTap(enabled = enabled) { if (vm.hasKey) { vm.selectOffer(offer.id); chat() }
            else vm.notice = "Connect an OpenRouter key above to start chatting." }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val saved = offer.id in prefs.favorites
            IconButton(onClick = {
                vm.update(vm.state.copy(favorites = if (saved) prefs.favorites - offer.id else prefs.favorites + offer.id))
            }, enabled = enabled && (saved || prefs.favorites.size < 50)) {
                Icon(if (saved) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                    if (saved) "Remove favorite " + offer.name else "Favorite " + offer.name)
            }
            Column(Modifier.weight(1f)) {
                Text(offer.name, style = MaterialTheme.typography.titleSmall)
                if (offer.id == "openrouter/free") Text("The model and provider can change on each request.")
                if (offer.supportsSearch()) Text("Web tools · paid search",style = MaterialTheme.typography.labelSmall)
                Text(offer.id, style = MaterialTheme.typography.bodySmall)
                if (offer.about.isNotBlank()) Text(offer.about, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall)
                Text(offer.rates, color = MaterialTheme.colorScheme.primary)
                if (offer.context > 0) Text("Model context · " + offer.context + " tokens")
            }
        }
    }
    if (matches.size > count) OutlinedButton(onClick = { count += 8 }) { Text("Show more") }
}
