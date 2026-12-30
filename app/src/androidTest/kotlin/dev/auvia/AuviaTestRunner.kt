package dev.auvia

import androidx.test.runner.AndroidJUnitRunner
import kotlinx.coroutines.runBlocking

/** Never permit test-only setup or credentials against the owner package. */
internal fun isPrivateCandidatePackage(name: String): Boolean =
    Regex("^dev\\.auvia\\.candidate[0-9]+$").matches(name)

internal fun isDisposableTestPackage(name: String): Boolean =
    isPrivateCandidatePackage(name) || name == "dev.auvia.debug"

/** Regular interaction tests exercise a returning user. The separate fresh-install capture covers onboarding. */
class AuviaTestRunner : AndroidJUnitRunner() {
    override fun onStart() {
        check(isDisposableTestPackage(targetContext.packageName)) {
            "Do not run the destructive test suite against an owner installation."
        }
        runBlocking { DeviceLedger(targetContext).markIntroduced() }
        super.onStart()
    }
}
