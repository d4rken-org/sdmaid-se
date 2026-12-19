package eu.darken.sdmse.main.core

import eu.darken.sdmse.common.theming.ThemeColor
import eu.darken.sdmse.common.theming.ThemeMode
import eu.darken.sdmse.common.theming.ThemeState
import eu.darken.sdmse.common.theming.ThemeStyle
import eu.darken.sdmse.common.upgrade.UpgradeRepo
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import testhelpers.coroutine.runTest2
import testhelpers.mockDataStoreValue

class EffectiveThemeStateTest : BaseTest() {

    private val stored = ThemeState(mode = ThemeMode.DARK, style = ThemeStyle.HIGH_CONTRAST, color = ThemeColor.SUNSET)

    private val settings = mockk<GeneralSettings>().apply {
        every { themeMode } returns mockDataStoreValue(stored.mode)
        every { themeStyle } returns mockDataStoreValue(stored.style)
        every { themeColor } returns mockDataStoreValue(stored.color)
    }

    private fun repo(isPro: Boolean, isSettled: Boolean = true, error: Throwable? = null) = mockk<UpgradeRepo>().apply {
        val info = mockk<UpgradeRepo.Info>().apply {
            every { this@apply.isPro } returns isPro
            every { this@apply.isSettled } returns isSettled
            every { this@apply.error } returns error
        }
        every { upgradeInfo } returns flowOf(info)
    }

    @Test
    fun `pro uses the stored theme`() = runTest2 {
        settings.effectiveThemeState(repo(isPro = true)).first() shouldBe stored
    }

    @Test
    fun `a confirmed non-pro user gets the default theme`() = runTest2 {
        settings.effectiveThemeState(repo(isPro = false)).first() shouldBe ThemeState()
    }

    @Test
    fun `an unconfirmed entitlement keeps the stored theme`() = runTest2 {
        settings.effectiveThemeState(repo(isPro = false, isSettled = false)).first() shouldBe stored
        settings.effectiveThemeState(repo(isPro = false, error = IllegalStateException())).first() shouldBe stored
    }
}
