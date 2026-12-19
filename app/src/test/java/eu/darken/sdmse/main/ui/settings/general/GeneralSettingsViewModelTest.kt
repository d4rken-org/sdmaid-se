package eu.darken.sdmse.main.ui.settings.general

import android.os.LocaleList
import eu.darken.sdmse.common.compose.tour.GuidedTourController
import eu.darken.sdmse.common.datastore.DataStoreValue
import eu.darken.sdmse.common.debug.DebugSettings
import eu.darken.sdmse.common.device.RomType
import eu.darken.sdmse.common.locale.LocaleManager
import eu.darken.sdmse.common.theming.ThemeColor
import eu.darken.sdmse.common.theming.ThemeMode
import eu.darken.sdmse.common.theming.ThemeStyle
import eu.darken.sdmse.common.updater.UpdateChecker
import eu.darken.sdmse.common.upgrade.UpgradeRepo
import eu.darken.sdmse.main.core.GeneralSettings
import eu.darken.sdmse.main.core.motd.MotdSettings
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import testhelpers.coroutine.TestDispatcherProvider
import testhelpers.coroutine.runTest2
import testhelpers.mockDataStoreValue

/**
 * Render state and writes of [GeneralSettingsViewModel], focused on the "show summary automatically"
 * setting: its state field maps from the right settings flow (the state combine is positional, so a
 * neighbouring boolean landing in the wrong slot is the failure mode) and its toggle writes it.
 */
internal class GeneralSettingsViewModelTest : BaseTest() {

    private class Harness(
        val vm: GeneralSettingsViewModel,
        val autoShowSetting: DataStoreValue<Boolean>,
    )

    /** Relaxed so `.value(x)` (which writes via `update {}`) answers and can be verified. */
    private fun mockBool(value: Boolean): DataStoreValue<Boolean> = mockk(relaxed = true) {
        every { flow } returns MutableStateFlow(value)
    }

    // TestScope extension: safeStateIn uses WhileSubscribed(5000), so without a live subscriber
    // vm.state stays at its initialValue and every assertion below would read State() defaults.
    private fun <T> writable(stored: T): DataStoreValue<T> = mockk(relaxed = true) {
        every { flow } returns MutableStateFlow(stored)
    }

    private fun TestScope.harness(
        summaryAutoShow: Boolean = true,
        isPro: Boolean = true,
        themeMode: DataStoreValue<ThemeMode> = writable(ThemeMode.DARK),
        themeStyle: DataStoreValue<ThemeStyle> = writable(ThemeStyle.MEDIUM_CONTRAST),
        themeColor: DataStoreValue<ThemeColor> = writable(ThemeColor.SUNSET),
    ): Harness {
        val autoShowSetting = mockBool(summaryAutoShow)
        val generalSettings = mockk<GeneralSettings>(relaxed = true).apply {
            every { enableDashboardOneClick } returns mockDataStoreValue(true)
            every { shortcutOneClickEnabled } returns mockDataStoreValue(true)
            every { this@apply.themeMode } returns themeMode
            every { this@apply.themeStyle } returns themeStyle
            every { this@apply.themeColor } returns themeColor
            every { usePreviews } returns mockDataStoreValue(true)
            every { romTypeDetection } returns mockDataStoreValue(RomType.AUTO)
            every { isUpdateCheckEnabled } returns mockDataStoreValue(true)
            every { oneClickCorpseFinderEnabled } returns mockDataStoreValue(true)
            every { oneClickSystemCleanerEnabled } returns mockDataStoreValue(true)
            every { oneClickAppCleanerEnabled } returns mockDataStoreValue(true)
            every { oneClickDeduplicatorEnabled } returns mockDataStoreValue(true)
            every { widgetOneClickEnabled } returns mockDataStoreValue(true)
            every { dashboardHeroAutoShow } returns autoShowSetting
        }
        val debugSettings = mockk<DebugSettings>(relaxed = true).apply {
            every { isDebugMode } returns mockDataStoreValue(true)
        }
        val motdSettings = mockk<MotdSettings>(relaxed = true).apply {
            every { isMotdEnabled } returns mockDataStoreValue(true)
        }
        val updateChecker = mockk<UpdateChecker>(relaxed = true).apply {
            coEvery { isCheckSupported() } returns true
        }
        val localeManager = mockk<LocaleManager>(relaxed = true).apply {
            // A mock, not LocaleList.getDefault(): the android.jar on the unit test classpath throws
            // on any real framework call.
            every { currentLocales } returns MutableStateFlow(mockk<LocaleList>(relaxed = true))
        }
        val proInfo = mockk<UpgradeRepo.Info>(relaxed = true).apply {
            every { this@apply.isPro } returns isPro
        }
        val upgradeRepo = mockk<UpgradeRepo>(relaxed = true).apply {
            every { upgradeInfo } returns MutableStateFlow(proInfo)
        }

        val vm = GeneralSettingsViewModel(
            dispatcherProvider = TestDispatcherProvider(),
            upgradeRepo = upgradeRepo,
            generalSettings = generalSettings,
            debugSettings = debugSettings,
            motdSettings = motdSettings,
            updateChecker = updateChecker,
            localeManager = localeManager,
            guidedTourController = mockk<GuidedTourController>(relaxed = true),
        )

        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            vm.state.collect { /* keep WhileSubscribed alive */ }
        }

        return Harness(vm = vm, autoShowSetting = autoShowSetting)
    }

    @Test
    fun `without Pro the theme rows show the default theme`() = runTest2 {
        val h = harness(isPro = false)
        advanceUntilIdle()

        h.vm.state.first().apply {
            themeMode shouldBe ThemeMode.SYSTEM
            themeStyle shouldBe ThemeStyle.DEFAULT
            themeColor shouldBe ThemeColor.GREEN
        }
    }

    @Test
    fun `without Pro theme changes leave every stored theme value alone`() = runTest2 {
        val mode = writable(ThemeMode.DARK)
        val style = writable(ThemeStyle.MEDIUM_CONTRAST)
        val color = writable(ThemeColor.SUNSET)
        val h = harness(isPro = false, themeMode = mode, themeStyle = style, themeColor = color)

        h.vm.setThemeMode(ThemeMode.LIGHT)
        h.vm.setThemeStyle(ThemeStyle.HIGH_CONTRAST)
        h.vm.setThemeColor(ThemeColor.AMOLED)
        advanceUntilIdle()

        coVerify(exactly = 0) { mode.update(any()) }
        coVerify(exactly = 0) { style.update(any()) }
        coVerify(exactly = 0) { color.update(any()) }
    }

    @Test
    fun `a Pro user's theme changes are all saved`() = runTest2 {
        val mode = writable(ThemeMode.DARK)
        val style = writable(ThemeStyle.MEDIUM_CONTRAST)
        val color = writable(ThemeColor.SUNSET)
        val h = harness(isPro = true, themeMode = mode, themeStyle = style, themeColor = color)

        h.vm.setThemeMode(ThemeMode.LIGHT)
        h.vm.setThemeStyle(ThemeStyle.HIGH_CONTRAST)
        h.vm.setThemeColor(ThemeColor.AMOLED)
        advanceUntilIdle()

        coVerify(exactly = 1) { mode.update(any()) }
        coVerify(exactly = 1) { style.update(any()) }
        coVerify(exactly = 1) { color.update(any()) }
    }

    @Test
    fun `dashboardSummaryAutoShow maps from the auto-show setting`() = runTest2 {
        // Every neighbouring boolean is deliberately true, so the false can only come from the flow
        // it is supposed to come from — the 17-input combine is positional.
        val h = harness(summaryAutoShow = false)
        advanceUntilIdle()

        val state = h.vm.state.first()
        state.dashboardSummaryAutoShow shouldBe false
        state.enableDashboardOneClick shouldBe true
        state.shortcutOneClickEnabled shouldBe true
        state.widgetOneClickEnabled shouldBe true
    }

    @Test
    fun `dashboardSummaryAutoShow is on when the setting is on`() = runTest2 {
        val h = harness(summaryAutoShow = true)
        advanceUntilIdle()

        h.vm.state.first().dashboardSummaryAutoShow shouldBe true
    }

    @Test
    fun `toggleDashboardSummaryAutoShow writes the setting`() = runTest2 {
        val h = harness()

        h.vm.toggleDashboardSummaryAutoShow(false)
        advanceUntilIdle()

        // .value(false) is an extension that writes through update {}.
        coVerify(exactly = 1) { h.autoShowSetting.update(any()) }
    }
}
