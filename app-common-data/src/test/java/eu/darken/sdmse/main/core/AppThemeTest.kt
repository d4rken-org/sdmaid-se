package eu.darken.sdmse.main.core

import eu.darken.sdmse.common.datastore.DataStoreValue
import eu.darken.sdmse.common.theming.ThemeColor
import eu.darken.sdmse.common.theming.ThemeMode
import eu.darken.sdmse.common.theming.ThemeState
import eu.darken.sdmse.common.theming.ThemeStyle
import eu.darken.sdmse.common.upgrade.UpgradeRepo
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class AppThemeTest : BaseTest() {

    private val stored = ThemeState(
        mode = ThemeMode.DARK,
        style = ThemeStyle.MATERIAL_YOU,
        color = ThemeColor.SUNSET,
    )

    @Test
    fun `with Pro access the stored theme applies`() {
        effectiveTheme(stored, isPro = true) shouldBe stored
    }

    @Test
    fun `a confirmed free user gets the default theme`() {
        effectiveTheme(stored, isPro = false) shouldBe ThemeState()
    }

    private fun <T> value(stored: T): DataStoreValue<T> = mockk { every { flow } returns MutableStateFlow(stored) }

    private val generalSettings = mockk<GeneralSettings> {
        every { themeMode } returns value(stored.mode)
        every { themeStyle } returns value(stored.style)
        every { themeColor } returns value(stored.color)
    }

    private fun info(pro: Boolean): UpgradeRepo.Info = mockk { every { isPro } returns pro }

    private fun repoOf(upgradeInfo: MutableSharedFlow<UpgradeRepo.Info>) =
        mockk<UpgradeRepo> { every { this@mockk.upgradeInfo } returns upgradeInfo }

    @Test
    fun `an owner's first activity already gets the stored theme`() = runTest {
        val upgradeInfo = MutableSharedFlow<UpgradeRepo.Info>(replay = 1).apply { tryEmit(info(pro = true)) }

        AppTheme(backgroundScope, generalSettings, repoOf(upgradeInfo)).current shouldBe stored
    }

    @Test
    fun `without an answer the app starts free, then follows Pro`() = runTest {
        val upgradeInfo = MutableSharedFlow<UpgradeRepo.Info>(replay = 1)
        val appTheme = AppTheme(backgroundScope, generalSettings, repoOf(upgradeInfo))

        appTheme.current shouldBe ThemeState()

        upgradeInfo.emit(info(pro = true))
        runCurrent()
        appTheme.current shouldBe stored

        upgradeInfo.emit(info(pro = false))
        runCurrent()
        appTheme.current shouldBe ThemeState()
    }
}
