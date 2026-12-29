package dev.auvia

import androidx.test.runner.AndroidJUnitRunner
import kotlinx.coroutines.runBlocking

/** Regular interaction tests exercise a returning user. The separate fresh-install capture covers onboarding. */
class AuviaTestRunner : AndroidJUnitRunner() {
    override fun onStart() {
        if (targetContext.packageName.endsWith(".candidate143") || targetContext.packageName.endsWith(".debug")) {
            runBlocking { DeviceLedger(targetContext).markIntroduced() }
        }
        super.onStart()
    }
}
