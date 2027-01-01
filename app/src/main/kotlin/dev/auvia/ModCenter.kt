package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

// Only bundled, signed data is admitted. Packages have no filesystem,
// account, network, background execution or arbitrary instruction surface.
internal data class ModPack private constructor(
    val title: String, val revision: Int, val finish: Finish, val look: VoiceLook,
    val speed: Int, val destination: Place, val preset: ReplyPreset, val step: DraftStep
) {
    val skill get() = SkillRecipe("Auvia · $title", revision, listOf(DraftStep.TRIM, DraftStep.REMOVE_EMPTY, step))
    val dock get() = DockPrefs(tabs = listOf(Shortcut(Place.CHAT, Mark.SPARK), Shortcut(destination),
        Shortcut(Place.LABS), Shortcut(Place.STUDIO)))
    fun theme(state: Workspace) = ThemeDraft.current(state).select(finish).let {
        it.copy(style = it.style.copy(speed = speed))
    }
    companion object {
        fun verified(raw: String, signature: String): ModPack {
            require(raw.length in 1..160 && signature.length in 1..512)
            val decode = Base64.getDecoder()
            val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(decode.decode(MOD_PUBLIC)))
            val check = Signature.getInstance("SHA256withRSA")
            check.initVerify(key)
            check.update(raw.toByteArray())
            require(check.verify(decode.decode(signature)))
            val t = raw.split('|')
            require(t.size == 9 && t[0] == "auvia-mod-1" && t[1].matches(Regex("[A-Za-z ]{1,24}")))
            return ModPack(t[1], t[2].toInt().also { require(it in 1..999) }, Finish.valueOf(t[3]),
                VoiceLook.valueOf(t[4]), t[5].toInt().also { require(it in 50..150) },
                Place.valueOf(t[6]), ReplyPreset.valueOf(t[7]), DraftStep.valueOf(t[8])).also { it.dock }
        }
    }
}

internal val modCatalog by lazy { signedMods.map { ModPack.verified(it.first, it.second) } }

// Store only touched settings beside the encrypted workspace. Removing a
// package preserves later user edits and changes made by other features.
internal data class ModState(val title: String, val version: Int, val original: ThemeDraft,
    val dock: DockPrefs, val look: VoiceLook, val model: String, val preset: ReplyPreset?) {
    fun encode(): String = JSONObject().put("title", title).put("revision", version)
        .put("theme", original.encode()).put("dock", dock.encode()).put("look", look.name)
        .put("model", model).put("preset", preset?.name.orEmpty()).toString()
    val installed get() = modCatalog.single { it.title == title && it.revision == version }
    companion object {
        fun read(raw: String): ModState? {
            if (raw.isEmpty()) return null
            require(raw.length <= 8192)
            val obj = JSONObject(raw)
            return ModState(obj.getString("title"), obj.getInt("revision"), ThemeDraft.decode(obj.getString("theme")),
                DockPrefs.decode(obj.getJSONObject("dock")), VoiceLook.valueOf(obj.getString("look")),
                obj.getString("model"), obj.getString("preset").takeIf { it.isNotEmpty() }?.let { ReplyPreset.valueOf(it) })
        }
    }
}

internal fun Workspace.removeMod(): Workspace {
    val history = ModState.read(modState) ?: return this
    val old = history.installed
    val a = appearance
    val style = history.original.style
    val expected = old.theme(copy(appearance = style, black = style.finish == Finish.BLACK)).style
    val original = a.copy(
        finish = if (a.finish == expected.finish) style.finish else a.finish,
        radius = if (a.radius == expected.radius) style.radius else a.radius,
        inset = if (a.inset == expected.inset) style.inset else a.inset,
        opacity = if (a.opacity == expected.opacity) style.opacity else a.opacity,
        speed = if (a.speed == expected.speed) style.speed else a.speed)
    var replies = replyPresets
    if (replies[history.model] == old.preset) {
        replies = if (history.preset == null) replies - history.model else replies + (history.model to history.preset)
    }
    return copy(appearance = original, black = if (a.finish == expected.finish) original.finish == Finish.BLACK else black,
        palette = if (palette == old.finish.tint) history.original.palette else palette,
        dock = if (dock == old.dock) history.dock else dock,
        voice = if (voice.look == old.look) voice.copy(look = history.look) else voice,
        replyPresets = replies, recipes = recipes - old.skill, modState = "")
}

internal fun Workspace.installMod(pack: ModPack, modelKey: String): Workspace {
    require(pack in modCatalog && modelKey.length in 1..512)
    val base = removeMod()
    require(base.recipes.size < 24 && base.recipes.none { it.name.equals(pack.skill.name, true) })
    require(base.replyPresets.size < 256 || modelKey in base.replyPresets)
    val original = ModState(pack.title, pack.revision, ThemeDraft.current(base), base.dock, base.voice.look,
        modelKey, base.replyPresets[modelKey])
    return pack.theme(base).applyTo(base).copy(dock = pack.dock,
        voice = base.voice.copy(look = pack.look), recipes = base.recipes + pack.skill,
        replyPresets = base.replyPresets + (modelKey to pack.preset), modState = original.encode())
}

@Composable
internal fun ModCenter(vm: AuviaModel) {
    var open by remember { mutableStateOf(false) }
    val state = vm.state
    val current = remember(state.modState) { runCatching { ModState.read(state.modState)?.installed }.getOrNull() }
    PreferenceRow("Mod Center", current?.let { it.title + " · v" + it.revision } ?: "Preview local packs", Mark.GRID) { open = true }
    if (!open) return
    val packs = remember { runCatching { modCatalog }.getOrDefault(emptyList()) }
    var pick by remember { mutableStateOf(current ?: packs.firstOrNull()) }
    val pack = pick
    val modelKey = vm.chatReasoningKey
    val safe = vm.loaded && vm.foreground && !vm.temporary && !vm.busy && !vm.importing && LiveCall.ticket == null
    val preview = remember(pack, state, modelKey) {
        runCatching { pack?.let { state.installMod(it, modelKey) } }.getOrNull()
    }
    val label = when {
        current == null -> "Install"
        pack == null || current.title != pack.title -> "Replace"
        current.revision > pack.revision -> "Roll back"
        current.revision < pack.revision -> "Update"
        else -> "Reapply"
    }
    ActionSheet(onDismissRequest = { open = false }, scrollBody = true, title = { Text("Mod Center") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (packs.isEmpty()) Text("Package verification failed. Settings are unchanged.")
                else {
                    Text("Signed packs · On this device", style = MaterialTheme.typography.labelLarge)
                    val names = packs.map { it.title }.distinct()
                    SectionTabs(names, names.indexOf(pack?.title ?: "")) { index ->
                        pick = packs.last { it.title == names[index] }
                    }
                    if (pack != null) {
                        val versions = packs.filter { it.title == pack.title }
                        SectionTabs(versions.map { "Version " + it.revision }, versions.indexOf(pack)) { pick = versions[it] }
                        ThemePreview(pack.theme(state), 1)
                        Text("Voice visual · " + pack.look.title + "   Motion · " + pack.speed + "%")
                        Text("Dock · " + pack.dock.tabs.joinToString(" · ") { it.place.title })
                        Text("Replies for the selected model · " + pack.preset.label)
                        Text("Labs · " + pack.skill.steps.joinToString(" → ") { it.title })
                        Text("Replaces the active pack. No account access, background tasks or network calls. Removing restores unchanged settings.",
                            style = MaterialTheme.typography.bodySmall)
                        if (preview == null) Text("Check skill names and available skill or preset slots.")
                        if (!safe) Text("Return to an idle, regular conversation to apply changes.")
                    }
                }
            }
        }, confirmButton = {
            Button(enabled = safe && preview != null, onClick = {
                if (state == vm.state && modelKey == vm.chatReasoningKey && preview != null) {
                    vm.update(preview)
                    open = false
                }
            }) { Text(label) }
        }, dismissButton = {
            if (current != null) TextButton(enabled = safe, onClick = {
                if (state == vm.state) { vm.update(state.removeMod()); open = false }
            }) { Text("Remove pack") }
            else TextButton(onClick = { open = false }) { Text("Cancel") }
        })
}

private const val MOD_PUBLIC = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA7m3lJyl6z/9cj/ebtkG4EahhrrwHsDYjOHSYbNFctSvp3DoKLZ44dW7vk6wxucXTAlhAykMjpPiDUn0QJ+al4Ol9y2pD9OqUYgYG3jT5fkZl594HnM/6baDprDK7ErJtJpgO3VBAzrnha5r5R1JyL5MPW51SI/MV8/8I1xx6qXgjnyrxvPmefpDhj8E9k5SiqhuQHC2dtlOSgcETiuZ6cPQ+2KEennXbc6RzK+SxdIjjwh4bpiHqBf7PWNfSNjoPspQbeGaU5KA2v9psc35prbw3mJTeWrRJdT5u8PJnYOpjv+7kvXESOj5L9g34GmyS8ghsBtVa7aKGNiDlnYiV6QIDAQAB"
internal val signedMods = listOf(
    "auvia-mod-1|Focus|1|MINIMAL|MINIMAL|90|NOTES|BRIEF|UNIQUE" to "rm3pykpquSOTi3H/F7GEJxk+62U6QQiA7O98zMYpOKaUy4Oaiarji6kmOOnHUHqjCF/OzRLkspRApwj4OBkSnVNOg6zlD7bEg/H6Xa0ipbooit7ulgLEXc8YkQP8YFspnpmWCvecP7q6vsUwbwMhbIH1D7USTmcMyr7uebO0MuD6smjVCit6iTb1o9A3JxTf2HXlVdT3eKJYjNuS5Nbp1YjOJC1UJGGWhiy8CD91C4HUcJbkfaqPchFMJ6Y/yEyy5rgLo8PAGd1TSRGWkwZxS9OSW2ZSeLqWdOFyPgcgs1BR+d5jCKkTmSDlIbRyDHCcp1exkamvTMF1NWT0GxTmdA==",
    "auvia-mod-1|Focus|2|MIDNIGHT|RIBBON|110|PROJECTS|BRIEF|BULLETS" to "ql/MDRVkdIZmMlb3uZzHDbkH+tIKFEoeROOD/yMfLCY4jqzURn+UUvv5pU4hvWDWXzOFxSKPpGQeABhpcu6FukYgaoBUj0glL/Crmj0z7MeYDyrEuqdJpwW3QyiCjeK7sSx4tS6d0TdOOzCGt0xD2+n6UtA9yDS59R7UgyaO2gBeOjRLHhfSYU3BwLeNgY4GdwPN25XF4t0BHitzT+ORrkiwHUBtE55yzeMmTh/vl3YpHp03rcV5LZPmfRlmfXi5vPC850hzWJrcoP+ADRCpBO2stl4YftrLPZay7cAJx432i4yV6aWR/L0eF8FjwsPn7az5QeObK8geP/g3ihdJwQ==",
    "auvia-mod-1|Create|1|WARM|HALO|100|TOOLS|CREATIVE|HEADING" to "RZPBGZbsJJGgVyo+rcctjTSNutybpLGESwx4/qqXN3VirzN7nKys5mqrSmaPBpUQucxbd5Th0xJLpW7dfrnx6Su+kD6ktkbO2rFkpanLmPkfD3Hv30rgUjV4pn3CyRVVGCvVVH+fJUyThTCruymyNKOuXQXtaJjdzoZJZGoOko3g58sVGbCL1x3LDU84ipxIol9njRc7eJlOEzV/fUeylrPmkHkNRewoaJXdXOirBVvvt30pdD+qX7qhSFwFPQexrPJnyfjJUlNBovzEYfvmlm6fRkiaKaRBO2cfeIbdaIdc2bUMtuVWwDloIvXM7UAIQEt3KqFjl2vkcOpJldSt/A==",
    "auvia-mod-1|Create|2|AURORA|LIQUID|115|TOOLS|CREATIVE|WRAP" to "fflB+XJRQE2xLK5chRpBIUmth9N9t8+mXm3m6GUjjv01V59CW6ib7+UPG0JvmkzGY/v80reLsY+k0iGxIEyZElEsiO8eqYNBND/ZeX8nYuRQ2JZChzJreRJfhxk6OppYg5s4voQW35XmIYmhQzfrJ+O/u2l2+sDZ5HJ15L+uoijkpkTMcs3kgEZKGMnvfpRUby7kqhO66//3TWP5EWDgAdQtedp5XmeqBMTjUr+3zJ+5Ahc4/qF212jeswa2KSMEFexr4ZFXELFtB64q9Wa/Ysb1vvCUv8VSTwpdnYFKOvjzKTCr0FelqDz6m6lVuiv4SlAEDpvk99Qi7E7LBpIx4Q==",
    "auvia-mod-1|Organize|1|BLACK|PULSE|90|CONNECTORS|STRUCTURED|SORT" to "qNy8iPjypAAZcK+JCSFnZlUT1J2O6fcYTfLRKMKMhUylDP9XdQISUaEkloJROnKUrSZrUiyQsBE+8y+R1BWuoehU747NX70cgQwLwAHeY2nHwq9jJClRPQx6KWsKWo6tY3PgXGKE+PWSc+IJnhbDdjSZMBh8XoFwjCH5ZOFzcuLAHQh4192pU/fQUzjyndkKAJpaEDeTu473K7fvfQ+CFT5ByUR5ixKYzqvW+FIgfkXzNeDqnYNTRr3OcW08cfAp3SlbQ9R0S19PvECEGgJ3/nrkD5CW+3TbpEGO0hDSy3MA5ko7a+SX/zR4lmGI1jGxCtfwzn0T9h+zgBPDZSBzPA==",
    "auvia-mod-1|Organize|2|EMERALD|GLOW|105|WORKFLOWS|STRUCTURED|UNIQUE" to "2/z1sUjoCMocIOKX2dNVsJvlUxe4lAyQzMEt/wuUMYEmeYGQzajivt7TUmTjgy8ZTOOO783rqgov8UlUCuoji23UOLTNVAohx3P4klO8GgatRWmQyPf8/NwPTE3n1RUtkurrNk8kn6HjmXh0mC5+dsIXCwnTXl5CMH0Or/Et6mhzvtEfN2cPnyS1sY0J8j3MjFO9KCvblLwE4Ur5VJvW6JoZOYsb9xznK6M8H1jYzatMRkxCW5OX7rFQ7ZnzdfGb36QEF5kZGoPClXwzTf+v+yOpcrXGtYv+nf9EQsZOvM0Zj/RoBk+nsiOoTsF/RoyoFiWHxYnyqQOyu4uMCXCfFw==",
)
