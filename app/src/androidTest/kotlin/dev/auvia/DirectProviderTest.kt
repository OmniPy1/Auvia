package dev.auvia

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test

class DirectProviderTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun oneKeyCannotAuthorizeOtherProvidersOrChangedDrafts() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(20000) { vm.loaded && !vm.keyBusy }
        val initial = ui.runOnIdle { vm.state }
        val before = vm.approvedSends
        fun ready() = ui.waitUntil(15000) { !vm.keyBusy }
        check(ui.activity.packageName.endsWith(".candidate143") || ui.activity.packageName.endsWith(".debug"))
        try {
            ui.runOnIdle { vm.open(); vm.setLocal(false) }
            ready()
            ui.runOnIdle { vm.switchProtocol(Route.GROQ) }
            ready()
            ui.runOnIdle {
                check(!vm.hasKey)
                vm.saveKey("local-test-secret")
            }
            ready()
            ui.runOnIdle {
                check(vm.hasKey && !vm.listing && vm.models.isEmpty())
                vm.chooseModel("test-model")
                vm.update(vm.state.copy(freeOnly = true))
                vm.draft = "Rewrite this paragraph."
                vm.prepare()
                check(vm.pending == null && !vm.busy)
                vm.prepareVoice(vm.draft)
                check(vm.pending == null && !vm.busy && vm.approvedSends == before)
                vm.update(vm.state.copy(freeOnly = false, voice = vm.state.voice.copy(voiceAutoSend = false)))
                vm.prepareVoice(vm.draft)
                check(vm.pending?.origin == Route.GROQ.fixedOrigin && !vm.busy)
                vm.dismiss()
                vm.update(vm.state.copy(voice = vm.state.voice.copy(voiceAutoSend = true)))
                vm.prepareVoice("Different transcript")
                check(vm.pending == null && !vm.busy && vm.approvedSends == before)
                vm.prepare()
                check(vm.pending?.origin == Route.GROQ.fixedOrigin && vm.pending?.model == "test-model")
                check(!vm.state.encode().contains("local-test-secret"))
                vm.draft = "Changed draft."
                vm.confirm()
                check(!vm.busy && vm.pending == null)
                vm.switchProtocol(Route.GEMINI)
            }
            ready()
            ui.runOnIdle {
                check(!vm.hasKey && vm.model.isEmpty())
                vm.switchProtocol(Route.GROQ)
            }
            ready()
            ui.runOnIdle {
                check(vm.hasKey && vm.model == "test-model")
                vm.prepare()
                check(vm.pending?.route == Route.GROQ)
                vm.saveKey("")
            }
            ready()
            ui.runOnIdle { check(vm.pending == null && !vm.hasKey && vm.approvedSends == before) }
        } finally {
            ready()
            ui.runOnIdle { vm.dismiss(); vm.update(initial); vm.open() }
        }
    }
}
