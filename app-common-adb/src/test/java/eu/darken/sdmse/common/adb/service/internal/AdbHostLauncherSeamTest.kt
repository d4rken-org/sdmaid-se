package eu.darken.sdmse.common.adb.service.internal

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class AdbHostLauncherSeamTest : BaseTest() {

    @Test
    fun `process name suffix only uses characters Shizuku forks accept`() {
        DefaultAdbHostLauncherSeam.PROCESS_NAME_SUFFIX shouldMatch Regex("^[a-zA-Z0-9_.]+$")
    }

    @Test
    fun `process name suffix is pinned`() {
        DefaultAdbHostLauncherSeam.PROCESS_NAME_SUFFIX shouldBe "adb"
    }
}
