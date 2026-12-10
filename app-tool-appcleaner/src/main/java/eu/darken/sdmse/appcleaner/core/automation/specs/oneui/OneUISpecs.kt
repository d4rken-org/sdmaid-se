package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import dagger.Binds
import dagger.Module
import dagger.Reusable
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import eu.darken.sdmse.appcleaner.R
import eu.darken.sdmse.appcleaner.core.automation.ClearCacheVerifications
import eu.darken.sdmse.appcleaner.core.automation.specs.AppCleanerSpecGenerator
import eu.darken.sdmse.appcleaner.core.automation.specs.CacheStatsReader
import eu.darken.sdmse.appcleaner.core.automation.specs.StorageEntryFinder
import eu.darken.sdmse.appcleaner.core.automation.specs.aosp.findRowSummaryText
import eu.darken.sdmse.appcleaner.core.automation.specs.aosp.findRowTitle
import eu.darken.sdmse.appcleaner.core.automation.specs.clickClearCache
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCacheProvider
import eu.darken.sdmse.automation.core.common.stepper.AutomationStep
import eu.darken.sdmse.automation.core.common.stepper.Stepper
import eu.darken.sdmse.automation.core.common.stepper.findClickableParent
import eu.darken.sdmse.automation.core.common.stepper.findNodeByLabel
import eu.darken.sdmse.automation.core.common.stepper.withShellFallbackHit
import eu.darken.sdmse.automation.core.common.tree.ShellMissBudget
import eu.darken.sdmse.automation.core.debug.AcsSimulation
import eu.darken.sdmse.automation.core.errors.StepAbortException
import eu.darken.sdmse.automation.core.specs.AutomationExplorer
import eu.darken.sdmse.automation.core.specs.AutomationSpec
import eu.darken.sdmse.automation.core.specs.defaultFindAndClick
import eu.darken.sdmse.automation.core.specs.defaultNodeRecovery
import eu.darken.sdmse.automation.core.specs.windowCheckDefaultSettings
import eu.darken.sdmse.automation.core.specs.windowLauncherDefaultSettings
import eu.darken.sdmse.common.ca.toCaString
import eu.darken.sdmse.common.debug.Bugs
import eu.darken.sdmse.common.debug.logging.Logging.Priority.INFO
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.debug.toVisualStrings
import eu.darken.sdmse.common.device.DeviceDetective
import eu.darken.sdmse.common.device.RomType
import eu.darken.sdmse.common.funnel.IPCFunnel
import eu.darken.sdmse.common.pkgs.features.Installed
import eu.darken.sdmse.common.pkgs.toPkgId
import eu.darken.sdmse.common.progress.withProgress
import eu.darken.sdmse.common.ui.SizeParser
import eu.darken.sdmse.common.device.RomTypeProvider
import javax.inject.Inject

@Reusable
class OneUISpecs @Inject constructor(
    private val ipcFunnel: IPCFunnel,
    private val deviceDetective: DeviceDetective,
    private val oneUILabels: OneUILabels,
    private val storageEntryFinder: StorageEntryFinder,
    private val romTypeProvider: RomTypeProvider,
    private val stepper: Stepper,
    private val inaccessibleCacheProvider: InaccessibleCacheProvider,
    private val hiddenBarFallback: OneUIHiddenBarFallback,
    private val verifications: ClearCacheVerifications,
) : AppCleanerSpecGenerator {

    override val tag: String = TAG

    override suspend fun isResponsible(pkg: Installed): Boolean {
        val romType = romTypeProvider.getRomType()
        if (romType == RomType.ONEUI) return true
        if (romType != RomType.AUTO) return false

        return deviceDetective.getROMType() == RomType.ONEUI
    }

    override suspend fun getClearCache(pkg: Installed): AutomationSpec {
        // Outlives plan replays.
        val shellBudget = ShellMissBudget()
        return object : AutomationSpec.Explorer {
            override val tag: String = TAG
            override suspend fun createPlan(): suspend AutomationExplorer.Context.() -> Unit = {
                mainPlan(pkg, shellBudget)
            }
        }
    }

    private val mainPlan: suspend AutomationExplorer.Context.(Installed, ShellMissBudget) -> Unit = plan@{ pkg, shellBudget ->
        log(TAG, INFO) { "Executing plan for ${pkg.installId} with context $this" }

        run {
            val storageEntryLabels =
                oneUILabels.getStorageEntryDynamic(this) + oneUILabels.getStorageEntryLabels(this)
            log(TAG) { "storageEntryLabels=${storageEntryLabels.toVisualStrings()}" }

            val antiLabels =
                oneUILabels.getMobileDataAntiDynamic(this) + oneUILabels.getMobileDataAntiLabels(this)
            log(TAG) { "antiLabels=${antiLabels.toVisualStrings()}" }

            val storageFinder = storageEntryFinder.storageFinderAOSP(storageEntryLabels, pkg, antiLabels)

            val step = AutomationStep(
                source = TAG,
                descriptionInternal = "Storage entry for $pkg",
                label = R.string.appcleaner_automation_progress_find_storage.toCaString(storageEntryLabels),
                windowLaunch = windowLauncherDefaultSettings(pkg),
                windowCheck = windowCheckDefaultSettings(SETTINGS_PKG, ipcFunnel, pkg),
                nodeRecovery = defaultNodeRecovery(pkg),
                nodeAction = defaultFindAndClick(finder = storageFinder),
            )
            stepper.withProgress(this) { process(this@plan, step) }
        }

        run {
            val clearCacheButtonLabels =
                oneUILabels.getClearCacheDynamic(this) + oneUILabels.getClearCacheLabels(this)
            log(TAG) { "clearCacheButtonLabels=${clearCacheButtonLabels.toVisualStrings()}" }

            val cacheStats = CacheStatsReader(host.scope, TAG) {
                AcsSimulation.cacheStats(pkg.id.name, inaccessibleCacheProvider.determineCache(pkg)?.totalSize)
            }
            val cacheRowLabels = oneUILabels.getCacheRowLabels(this)
            val hiddenBar = hiddenBarFallback.Session(
                pkg = pkg,
                clearCacheLabels = clearCacheButtonLabels,
                cacheRowLabels = cacheRowLabels,
                dataRowLabels = oneUILabels.getDataRowLabels(this),
            )
            val sizeParser = runCatching { SizeParser(host.service) }.getOrNull()
            val readCacheRow: suspend () -> Long? = {
                host.windowRoot()?.findRowTitle(cacheRowLabels)?.findRowSummaryText()?.let { raw ->
                    sizeParser?.let { parser -> runCatching { parser.parse(raw) }.getOrNull() }
                }
            }

            val step = AutomationStep(
                source = TAG,
                descriptionInternal = "Clear cache for $pkg",
                label = R.string.appcleaner_automation_progress_find_clear_cache.toCaString(clearCacheButtonLabels),
                windowCheck = windowCheckDefaultSettings(SETTINGS_PKG, ipcFunnel, pkg),
                nodeAction = action@{
                    // Accessibility tree, then the shell tree (ADB), then the hidden-bar pill walk.
                    val hit = withShellFallbackHit(shellBudget) { tree -> findNodeByLabel(clearCacheButtonLabels, tree) }
                    if (hit == null) {
                        // True only for a press that a cache drop verified (PressOutcome.CLEARED).
                        if (hiddenBar.onNoLabel(this)) {
                            verifications.markVerified(pkg.installId)
                            return@action true
                        }
                        // A spent budget means the shell route was tried. With the walk unable to act too, end
                        // the app now instead of retrying until the step and plan timeouts.
                        if (!shellBudget.canTry() && hiddenBar.cannotAct()) {
                            throw StepAbortException(
                                "Neither the shell route ($shellBudget) nor the hidden-bar walk can clear $pkg",
                                replayable = false,
                            )
                        }
                        return@action false
                    }
                    if (hit.fromShell) {
                        val verified = clickClearCacheViaShell(hit.value, pkg, cacheStats, shellBudget, readCacheRow)
                        if (verified) {
                            hiddenBar.onShellVerified(this)
                            // A dry run reports its click as verified without one.
                            if (!Bugs.isDryRun) verifications.markVerified(pkg.installId)
                        }
                        return@action verified
                    }
                    var target = hit.value

                    // On older One UI: text is on the button itself (clickable)
                    // On One UI 8.5+: text is nested, need to find clickable parent
                    if (!target.isClickable) {
                        log(TAG) { "Clear cache element not clickable, finding parent: $target" }
                        target = findClickableParent(node = target) ?: return@action false
                    }

                    clickClearCache(isDryRun = Bugs.isDryRun, pkg = pkg, node = target)
                },
            )
            stepper.withProgress(this) { process(this@plan, step) }
        }
    }

    @Module @InstallIn(SingletonComponent::class)
    abstract class DIM {
        @Binds @IntoSet abstract fun mod(mod: OneUISpecs): AppCleanerSpecGenerator
    }

    companion object {
        val SETTINGS_PKG = "com.android.settings".toPkgId()

        private val TAG: String = logTag("AppCleaner", "Automation", "OneUI", "Specs")
    }

}
