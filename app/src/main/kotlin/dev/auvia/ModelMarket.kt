package dev.auvia

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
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

@Composable
internal fun RouterMarket(vm: AuviaModel) {
    val enabled = !vm.busy && !vm.listing && !vm.keyBusy
    var key by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var tier by remember { mutableStateOf(if (vm.offers.any { it.id == vm.model && !it.free }) Tier.PAID else Tier.FREE) }
    var group by remember { mutableStateOf(Listing.ALL) }
    var count by remember { mutableIntStateOf(8) }
    Text("OpenRouter · API key required for chat, including free models", style = MaterialTheme.typography.titleMedium)
    Text("Use a separate spending-limited inference key. Auvia encrypts it on this device and sends it only to openrouter.ai. Revoke it at the provider.")
    if (vm.hasKey) {
        OutlinedButton(enabled = enabled, onClick = { vm.saveKey("") }) { Text("Remove saved key") }
    } else {
        OutlinedTextField(key, { key = it.take(512) }, Modifier.fillMaxWidth(), singleLine = true,
            shape = fieldShape(), label = { Text("OpenRouter API key") }, enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation())
        OutlinedButton(enabled = enabled && key.isNotBlank(), onClick = { vm.saveKey(key.trim()); key = "" }) { Text("Save key on device") }
    }
    Text("Load the public text catalog without your key or draft. Rates and availability can change. The provider’s terms and limits apply.")
    Button(enabled = enabled, onClick = vm::discover) { Text(if (vm.listing) "Loading…" else "Refresh catalog") }
    if (vm.hasKey) {
        OutlinedButton(enabled = enabled, onClick = { vm.discoverForAccount() }) { Text("Check my account’s models") }
        Text("Sends the saved key to OpenRouter to filter by account preferences and privacy rules. No prompt is sent. Quotas and runtime availability can still change.", style = MaterialTheme.typography.bodySmall)
    }
    if (vm.offers.isNotEmpty()) {
        val freeCount = vm.offers.count { it.free }
        Text((if (vm.accountCatalog) "Account" else "Public") + " · " + freeCount + " free · " + (vm.offers.size - freeCount) + " paid · chat candidates")
    }
    val auto = vm.offers.find { it.id == "openrouter/free" && it.free }
    if (auto != null) {
        OutlinedButton(enabled = enabled, onClick = {
            tier = Tier.FREE
            group = Listing.ALL
            query = ""
            vm.dismiss()
            vm.model = auto.id
        }) { Text("Let OpenRouter choose a free model") }
        Text("Model and provider can vary on every request. A key is still required.", style = MaterialTheme.typography.bodySmall)
    }
    val selected = vm.offers.find { it.id == vm.model }
    if (selected != null) {
        Text("Selected · " + selected.id, color = MaterialTheme.colorScheme.primary)
        Text(selected.rates)
    } else Text("Select a model from a current catalog before sending.")
    if (vm.offers.isEmpty()) return
    OutlinedTextField(query, { query = it.take(100); count = 8 }, Modifier.fillMaxWidth(), shape = fieldShape(),
        singleLine = true, label = { Text("Find a model or publisher") })
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tier.entries.forEach { t ->
            FilterChip(tier == t, {
                tier = t
                count = 8
                if (selected != null && t != Tier.ALL && selected.free != (t == Tier.FREE)) {
                    vm.dismiss()
                    vm.model = ""
                }
            }, enabled = enabled, label = { Text(t.title) })
        }
    }
    ListingFilter(group) { group = it; count = 8 }
    val matches = remember(vm.offers,query,tier,group) { vm.offers.matching(tier,query,group) }
    Text(matches.size.toString() + " matches · select a row to use it")
    matches.take(count).forEach { offer ->
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { vm.dismiss(); vm.model = offer.id }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            RadioButton(vm.model == offer.id, null, Modifier.padding(end = 12.dp))
            Column(Modifier.weight(1f)) {
                Text(offer.name, style = MaterialTheme.typography.titleSmall)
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
