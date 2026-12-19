package eu.darken.sdmse.appcontrol.core

import eu.darken.sdmse.appcontrol.core.archive.ArchiveException
import eu.darken.sdmse.appcontrol.core.archive.ArchiveSupport
import eu.darken.sdmse.appcontrol.core.archive.ArchiveTask
import eu.darken.sdmse.appcontrol.core.archive.ArchiveUnavailableException
import eu.darken.sdmse.appcontrol.core.export.AppExportTask
import eu.darken.sdmse.appcontrol.core.export.AppExporter
import eu.darken.sdmse.appcontrol.core.forcestop.ForceStopper
import eu.darken.sdmse.appcontrol.core.restore.RestoreException
import eu.darken.sdmse.appcontrol.core.restore.RestoreTask
import eu.darken.sdmse.appcontrol.core.restore.RestoreUnavailableException
import eu.darken.sdmse.appcontrol.core.restore.Restorer
import eu.darken.sdmse.appcontrol.core.toggle.AppControlToggleTask
import eu.darken.sdmse.appcontrol.core.toggle.ComponentToggler
import eu.darken.sdmse.appcontrol.core.uninstall.Uninstaller
import eu.darken.sdmse.appcontrol.core.archive.Archiver
import eu.darken.sdmse.automation.core.AutomationSubmitter
import eu.darken.sdmse.automation.core.errors.AUTOMATION_FAILURE_LIMIT
import eu.darken.sdmse.automation.core.errors.AutomationCompatibilityException
import eu.darken.sdmse.automation.core.errors.AutomationTimeoutException
import eu.darken.sdmse.common.adb.AdbManager
import eu.darken.sdmse.common.pkgs.Pkg
import eu.darken.sdmse.common.pkgs.features.InstallDetails
import eu.darken.sdmse.common.pkgs.features.InstallId
import eu.darken.sdmse.common.pkgs.features.Installed
import eu.darken.sdmse.common.progress.Progress
import eu.darken.sdmse.common.root.RootManager
import eu.darken.sdmse.common.sharedresource.SharedResource
import eu.darken.sdmse.common.upgrade.UpgradeRepo
import eu.darken.sdmse.common.user.UserHandle2
import eu.darken.sdmse.common.user.UserManager2
import eu.darken.sdmse.common.user.UserProfile2
import eu.darken.sdmse.setup.SetupModule
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import testhelpers.coroutine.runTest2
import java.time.Instant
import javax.inject.Provider

class AppControlTest : BaseTest() {

    // AppControl wraps work in keepResourceHoldersAlive(appScan), which calls
    // addChild(sharedResource) + sharedResource.get() on it. Plain MockK mocks fail at those
    // calls — so we wire appScan to a real SharedResource.createKeepAlive(...) backed by a
    // long-lived scope. Mirrors the pattern in CorpseFinderTest.
    private val keepAliveScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @AfterEach
    fun stopKeepAliveScope() {
        keepAliveScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }

    private val systemUserHandle = UserHandle2(handleId = 0)

    private fun setupModuleStateCurrent(complete: Boolean): SetupModule.State.Current =
        object : SetupModule.State.Current {
            override val type = SetupModule.Type.INVENTORY
            override val isComplete: Boolean = complete
        }

    private fun fakeSetupModule(type: SetupModule.Type, complete: Boolean): SetupModule =
        mockk<SetupModule>().apply {
            // state is a Flow<State>; the .first() lookup walks .filterIsInstance<Current>()
            // before reading isComplete. Emit a Current with the requested completion.
            every { state } returns flowOf(
                object : SetupModule.State.Current {
                    override val type = type
                    override val isComplete: Boolean = complete
                },
            )
            coJustRun { refresh() }
        }

    private class Setup(
        val appControl: AppControl,
        val appScan: AppScan,
        val componentToggler: ComponentToggler,
        val archiver: Archiver,
        val restorer: Restorer,
    )

    private fun setupAppControl(
        appExporter: AppExporter? = null,
        canInfoActive: Boolean = true,
        canInfoSize: Boolean = true,
        canInfoScreenTime: Boolean = true,
        useAcs: Boolean = false,
        useRoot: Boolean = false,
        useAdb: Boolean = false,
        archiveEnabled: Boolean = false,
        appsReturnedByScan: Set<AppInfo> = emptySet(),
        usageStatsSetupModuleOverride: SetupModule? = null,
        storageSetupModuleOverride: SetupModule? = null,
        isPro: Boolean = true,
    ): Setup {
        val appScan = mockk<AppScan>().apply {
            every { sharedResource } returns SharedResource.createKeepAlive("appScan", keepAliveScope)
            // performScan forwards the scanner's progress, so the strict mock has to answer it.
            every { progress } returns flowOf(Progress.Data())
            coEvery { allApps(any(), any(), any(), any()) } returns appsReturnedByScan
            coJustRun { refresh() }
        }

        // Production: canInfoActive = usageStatsSetupModule.isComplete OR useRoot OR useAdb.
        // Drive it through the setup module so the production combine still wires up the same way.
        val usageStatsSetupModule = usageStatsSetupModuleOverride
            ?: fakeSetupModule(SetupModule.Type.USAGE_STATS, canInfoActive)
        // canInfoSize = usageStatsSetupModule.isComplete AND storageSetupModule.isComplete.
        // Both must be true for canInfoSize=true. usage is already set above; storage must match
        // canInfoSize to control the AND product. When `canInfoSize` is requested true but the
        // usage flag is false, the AND fails and canInfoSize ends up false — that's intentional;
        // we tighten the test fixture to match the production formula.
        val storageSetupModule = storageSetupModuleOverride
            ?: fakeSetupModule(SetupModule.Type.STORAGE, canInfoSize)
        val appInventorySetupModule = fakeSetupModule(SetupModule.Type.INVENTORY, complete = true)

        val automationSubmitter = mockk<AutomationSubmitter>().apply {
            every { this@apply.useAcs } returns flowOf(useAcs)
        }
        val rootManager = mockk<RootManager>().apply {
            every { this@apply.useRoot } returns flowOf(useRoot)
        }
        val adbManager = mockk<AdbManager>().apply {
            every { this@apply.useAdb } returns flowOf(useAdb)
        }

        val archiveSupport = mockk<ArchiveSupport>().apply {
            every { isArchivingEnabled } returns archiveEnabled
        }

        val userManager = mockk<UserManager2>().apply {
            coEvery { currentUser() } returns UserProfile2(handle = systemUserHandle)
        }

        val componentToggler = mockk<ComponentToggler>(relaxed = true).apply {
            // A relaxed mock would swallow the lambda, and with it the whole toggle loop.
            coEvery { useRes<Unit>(any()) } coAnswers { firstArg<suspend (Any) -> Unit>().invoke(Unit) }
        }
        val forceStopper = mockk<ForceStopper>(relaxed = true)
        val uninstaller = mockk<Uninstaller>(relaxed = true)
        val archiver = mockk<Archiver>(relaxed = true).apply {
            // A relaxed mock would swallow the lambda, and with it the whole archive loop.
            coEvery { useRes<Unit>(any()) } coAnswers { firstArg<suspend (Any) -> Unit>().invoke(Unit) }
        }
        val restorer = mockk<Restorer>(relaxed = true).apply {
            coEvery { useRes<Unit>(any()) } coAnswers { firstArg<suspend (Any) -> Unit>().invoke(Unit) }
        }
        val appExporterProvider = mockk<Provider<AppExporter>>(relaxed = true).apply {
            appExporter?.let { every { get() } returns it }
        }

        val upgradeInfo = mockk<UpgradeRepo.Info>().apply {
            every { this@apply.isPro } returns isPro
            every { isSettled } returns true
            every { error } returns null
        }
        val upgradeRepo = mockk<UpgradeRepo>(relaxed = true).apply {
            // Hot and never-completing like the production repos, so the Pro gate can deny.
            every { this@apply.upgradeInfo } returns MutableStateFlow(upgradeInfo)
        }

        val appControl = AppControl(
            appScope = keepAliveScope,
            userManager = userManager,
            componentToggler = componentToggler,
            forceStopper = forceStopper,
            uninstaller = uninstaller,
            archiver = archiver,
            restorer = restorer,
            archiveSupport = archiveSupport,
            usageStatsSetupModule = usageStatsSetupModule,
            storageSetupModule = storageSetupModule,
            rootManager = rootManager,
            adbManager = adbManager,
            appExporterProvider = appExporterProvider,
            appInventorySetupModule = appInventorySetupModule,
            automationManager = automationSubmitter,
            appScan = appScan,
            upgradeRepo = upgradeRepo,
        )
        return Setup(
            appControl = appControl,
            appScan = appScan,
            componentToggler = componentToggler,
            archiver = archiver,
            restorer = restorer,
        )
    }

    private fun buildScanTask(
        loadInfoSize: Boolean = false,
        loadInfoActive: Boolean = false,
        loadInfoScreenTime: Boolean = false,
        includeMultiUser: Boolean = false,
        refreshPkgCache: Boolean = false,
    ) = AppControlScanTask(
        refreshPkgCache = refreshPkgCache,
        loadInfoSize = loadInfoSize,
        loadInfoActive = loadInfoActive,
        loadInfoScreenTime = loadInfoScreenTime,
        includeMultiUser = includeMultiUser,
    )

    private suspend fun AppControl.dataFromState(): AppControl.Data? =
        state.map { it.data }.first()

    // ─────────────────────────── hasInfoActive regression ───────────────────────────

    @Test
    fun `performScan hasInfoActive is true when loadInfoActive and canInfoActive both true`() = runTest2 {
        // Regression test for the fixed copy-paste bug at AppControl.kt:174 — hasInfoActive used
        // to read `loadInfoSize && canInfoSize`. This test pins the correct formula:
        // hasInfoActive = loadInfoActive && canInfoActive.
        val setup = setupAppControl(canInfoActive = true, canInfoSize = true)

        setup.appControl.submit(buildScanTask(loadInfoActive = true))

        val data = setup.appControl.dataFromState()!!
        data.hasInfoActive shouldBe true
    }

    @Test
    fun `performScan hasInfoActive is false when loadInfoActive is true but canInfoActive is false`() = runTest2 {
        // Capability gate: even if the task asks for active info, the device must be able to
        // provide it. Without canInfoActive, hasInfoActive must be false regardless of inputs.
        val setup = setupAppControl(canInfoActive = false, canInfoSize = true)

        setup.appControl.submit(buildScanTask(loadInfoActive = true))

        val data = setup.appControl.dataFromState()!!
        data.hasInfoActive shouldBe false
    }

    @Test
    fun `performScan hasInfoActive is false when loadInfoActive is false`() = runTest2 {
        val setup = setupAppControl(canInfoActive = true, canInfoSize = true)

        setup.appControl.submit(buildScanTask(loadInfoActive = false))

        val data = setup.appControl.dataFromState()!!
        data.hasInfoActive shouldBe false
    }

    @Test
    fun `performScan hasInfoActive ignores size inputs entirely`() = runTest2 {
        // The bug: hasInfoActive used to be `loadInfoSize && canInfoSize`. Two regression-shaped
        // cases that would have failed under the bug:
        //
        //   1) loadInfoSize=true,  loadInfoActive=false → bug: hasInfoActive=true (wrong)
        //   2) loadInfoSize=false, loadInfoActive=true  → bug: hasInfoActive=false (wrong)
        //
        // Both must now follow the loadInfoActive input.
        val sizeOnlySetup = setupAppControl(canInfoActive = true, canInfoSize = true)
        sizeOnlySetup.appControl.submit(
            buildScanTask(loadInfoSize = true, loadInfoActive = false),
        )
        // Case 1: size requested, active not requested → hasInfoActive must be false even though
        // size flags are true.
        sizeOnlySetup.appControl.dataFromState()!!.hasInfoActive shouldBe false

        val activeOnlySetup = setupAppControl(canInfoActive = true, canInfoSize = true)
        activeOnlySetup.appControl.submit(
            buildScanTask(loadInfoSize = false, loadInfoActive = true),
        )
        // Case 2: active requested, size not requested → hasInfoActive must be true even though
        // size flags are false.
        activeOnlySetup.appControl.dataFromState()!!.hasInfoActive shouldBe true
    }

    // ─────────────────────────── neighbour fields ───────────────────────────

    @Test
    fun `performScan hasInfoSize follows loadInfoSize AND canInfoSize`() = runTest2 {
        // Sanity check on the field that was the source of the bug — its own formula must
        // still be the correct one.
        val setup = setupAppControl(canInfoActive = true, canInfoSize = true)

        setup.appControl.submit(buildScanTask(loadInfoSize = true))

        setup.appControl.dataFromState()!!.hasInfoSize shouldBe true
    }

    @Test
    fun `performScan hasInfoScreenTime follows loadInfoScreenTime AND canInfoScreenTime`() = runTest2 {
        val setup = setupAppControl(canInfoActive = true, canInfoSize = true)

        setup.appControl.submit(buildScanTask(loadInfoScreenTime = true))

        setup.appControl.dataFromState()!!.hasInfoScreenTime shouldBe true
    }

    @Test
    fun `performScan hasIncludedMultiUser follows includeMultiUser AND canIncludeMultiUser`() = runTest2 {
        // canIncludeMultiUser = useRoot || useAdb. Without either, hasIncludedMultiUser must be
        // false even when the task requested includeMultiUser.
        val noPriv = setupAppControl(useRoot = false, useAdb = false)
        noPriv.appControl.submit(buildScanTask(includeMultiUser = true))
        noPriv.appControl.dataFromState()!!.hasIncludedMultiUser shouldBe false

        val rooted = setupAppControl(useRoot = true)
        rooted.appControl.submit(buildScanTask(includeMultiUser = true))
        rooted.appControl.dataFromState()!!.hasIncludedMultiUser shouldBe true
    }

    @Test
    fun `without Pro a stored multi-user setting scans only the current user`() = runTest2 {
        val setup = setupAppControl(useRoot = true, isPro = false)

        setup.appControl.submit(buildScanTask(includeMultiUser = true))

        coVerify { setup.appScan.allApps(systemUserHandle, any(), any(), any()) }
        coVerify(exactly = 0) { setup.appScan.allApps(null, any(), any(), any()) }
        setup.appControl.dataFromState()!!.hasIncludedMultiUser shouldBe false
        // A settled non-Pro state is an answer, the scan must not wait for a purchase to show up.
        testScheduler.currentTime shouldBe 0L
    }

    // ─────────────────────────── scan returns Result with item count ───────────────────────────

    @Test
    fun `performScan returns a Result reflecting the AppInfo set size`() = runTest2 {
        val pretendApps = setOf(
            mockk<AppInfo>(relaxed = true),
            mockk<AppInfo>(relaxed = true),
            mockk<AppInfo>(relaxed = true),
        )
        val setup = setupAppControl(appsReturnedByScan = pretendApps)

        val result = setup.appControl.submit(buildScanTask())

        result.shouldBeInstanceOf<AppControlScanTask.Result>()
        setup.appControl.dataFromState()!!.apps.size shouldBe 3
    }

    // ─────────────────────────── scan delegates to AppScan with computed flags ───────────────────────────

    @Test
    fun `performScan passes effective canInfoActive into AppScan allApps`() = runTest2 {
        // The actual loader call must receive the AND of the task flag and the device capability,
        // not the raw task flag. This test would catch a regression that forwards `task.loadInfoActive`
        // directly (bypassing the capability gate) — symmetric to the hasInfoActive bug surface.
        val setup = setupAppControl(canInfoActive = false)

        val includeActiveSlot = slot<Boolean>()
        coEvery {
            setup.appScan.allApps(
                user = any(),
                includeUsage = any(),
                includeActive = capture(includeActiveSlot),
                includeSize = any(),
            )
        } returns emptySet()

        setup.appControl.submit(buildScanTask(loadInfoActive = true))

        // canInfoActive=false → AND collapses to false.
        includeActiveSlot.captured shouldBe false
    }

    // ─────────────────────────── cancelled scan ───────────────────────────

    @Test
    fun `a cancelled scan restores the data the list was already showing`() = runTest2 {
        // performScan clears the data before scanning, so at the moment a cancel lands the tool
        // holds nothing and the list falls back to its empty placeholder. Cancelling a Refresh must
        // not destroy the list the user already had.
        val setup = setupAppControl(appsReturnedByScan = setOf(installedApp("eu.thlab.first")))

        setup.appControl.submit(buildScanTask())
        val before = setup.appControl.dataFromState()!!

        val scanStarted = CompletableDeferred<Unit>()
        coEvery { setup.appScan.allApps(any(), any(), any(), any()) } coAnswers {
            scanStarted.complete(Unit)
            awaitCancellation()
        }

        val job = launch { setup.appControl.submit(buildScanTask()) }
        scanStarted.await()
        job.cancelAndJoin()

        setup.appControl.dataFromState() shouldBe before
    }

    // ─────────────────────────── export batch resilience ───────────────────────────

    private fun installedApp(pkgName: String): AppInfo {
        val pkg = mockk<Installed>(relaxed = true).apply {
            every { id } returns Pkg.Id(pkgName)
            every { packageName } returns pkgName
            every { label } returns null
            every { userHandle } returns systemUserHandle
            every { installId } returns InstallId(Pkg.Id(pkgName), systemUserHandle)
        }
        return AppInfo(
            pkg = pkg,
            isActive = null,
            sizes = null,
            usage = null,
            userProfile = null,
            canBeToggled = false,
            canBeStopped = false,
            canBeExported = true,
            canBeDeleted = false,
            canBeArchived = false,
            canBeRestored = false,
        )
    }

    @Test
    fun `performExportSave records a target that is missing from the snapshot as failed`() = runTest2 {
        // A refresh or an uninstall between scan and export removes the target from the snapshot. That
        // lookup used to sit outside the try, so it tore down the batch and discarded finished exports.
        val first = installedApp("eu.thlab.first")
        val third = installedApp("eu.thlab.third")
        val goneId = InstallId(Pkg.Id("eu.thlab.gone"), systemUserHandle)

        lateinit var appControl: AppControl
        val progressAtSave = mutableListOf<Long>()
        val exporter = mockk<AppExporter>().apply {
            every { progress } returns flowOf(null)
            coEvery { save(any(), any()) } coAnswers {
                progressAtSave.add(appControl.progress.first()?.count?.current ?: -1L)
                AppExporter.Result(
                    installId = firstArg<AppInfo>().installId,
                    baseApk = null,
                    extraSources = null,
                    savePath = mockk(),
                    exportSize = 1L,
                )
            }
        }

        val setup = setupAppControl(appExporter = exporter, appsReturnedByScan = setOf(first, third))
        appControl = setup.appControl
        appControl.submit(buildScanTask())

        val result = appControl.submit(
            AppExportTask(
                targets = setOf(first.installId, goneId, third.installId),
                savePath = mockk(),
            )
        )

        val exportResult = result.shouldBeInstanceOf<AppExportTask.Result>()
        exportResult.failed shouldBe setOf(goneId)
        exportResult.success.map { it.installId } shouldBe listOf(first.installId, third.installId)
        // The third export starts at 2, i.e. the missing target advanced the counter like any other.
        progressAtSave shouldBe listOf(0L, 2L)
    }

    // ─────────────────────────── performToggle ───────────────────────────

    private fun toggleApp(
        pkgName: String,
        enabled: Boolean,
        canBeToggled: Boolean,
        user: UserHandle2 = systemUserHandle,
    ): AppInfo {
        val pkgId = Pkg.Id(pkgName)
        val pkg = mockk<Installed>(relaxed = true, moreInterfaces = arrayOf(InstallDetails::class)).apply {
            every { id } returns pkgId
            every { packageName } returns pkgName
            every { label } returns null
            every { userHandle } returns user
            every { installId } returns InstallId(pkgId, user)
            every { (this@apply as InstallDetails).isEnabled } returns enabled
        }
        return AppInfo(
            pkg = pkg,
            isActive = null,
            sizes = null,
            usage = null,
            userProfile = null,
            canBeToggled = canBeToggled,
            canBeStopped = false,
            canBeExported = false,
            canBeDeleted = false,
            canBeArchived = false,
            canBeRestored = false,
        )
    }

    /** Answers the post-refresh re-query with whatever [fresh] holds for the requested pkgId. */
    private fun Setup.stubReQuery(vararg fresh: AppInfo) {
        coEvery { appScan.app(any(), any(), any(), any(), any()) } answers {
            fresh.filter { it.id == firstArg<Pkg.Id>() }.toSet()
        }
    }

    @Test
    fun `a target that cannot be toggled is skipped instead of dispatched`() = runTest2 {
        // The reported symptom: a package that is not installed for this user was submitted to
        // changePackageState anyway and then reported as successfully enabled.
        val hidden = toggleApp("eu.thlab.hidden", enabled = true, canBeToggled = false)
        val setup = setupAppControl(appsReturnedByScan = setOf(hidden))
        setup.appControl.submit(buildScanTask())

        val result = setup.appControl.submit(AppControlToggleTask(targets = setOf(hidden.installId)))

        coVerify(exactly = 0) { setup.componentToggler.changePackageState(any(), any()) }
        result shouldBe AppControlToggleTask.Result(
            enabled = emptySet(),
            disabled = emptySet(),
            failed = emptySet(),
            skipped = setOf(hidden.installId),
        )
    }

    @Test
    fun `an all-skipped task returns without refreshing the package cache`() = runTest2 {
        // Nothing changed, so a full package repository rebuild is wasted work, and a failure
        // inside it would throw away the skip report.
        val hidden = toggleApp("eu.thlab.hidden", enabled = true, canBeToggled = false)
        val setup = setupAppControl(appsReturnedByScan = setOf(hidden))
        setup.appControl.submit(buildScanTask())

        setup.appControl.submit(AppControlToggleTask(targets = setOf(hidden.installId)))

        coVerify(exactly = 0) { setup.appScan.refresh() }
    }

    @Test
    fun `a mixed selection dispatches only the togglable target`() = runTest2 {
        val hidden = toggleApp("eu.thlab.hidden", enabled = true, canBeToggled = false)
        val normal = toggleApp("eu.thlab.normal", enabled = true, canBeToggled = true)
        // Hoisted: reading them inside a verify block would register as calls to verify.
        val hiddenId = hidden.installId
        val normalId = normal.installId
        val setup = setupAppControl(appsReturnedByScan = setOf(hidden, normal))
        setup.appControl.submit(buildScanTask())
        setup.stubReQuery(toggleApp("eu.thlab.normal", enabled = false, canBeToggled = true))

        val result = setup.appControl.submit(AppControlToggleTask(targets = setOf(hiddenId, normalId)))

        coVerify(exactly = 1) { setup.componentToggler.changePackageState(normalId, false) }
        coVerify(exactly = 0) { setup.componentToggler.changePackageState(hiddenId, any()) }
        result shouldBe AppControlToggleTask.Result(
            enabled = emptySet(),
            disabled = setOf(normalId),
            failed = emptySet(),
            skipped = setOf(hiddenId),
        )
    }

    @Test
    fun `a toggle the refreshed data confirms is reported as toggled`() = runTest2 {
        val target = toggleApp("eu.thlab.normal", enabled = false, canBeToggled = true)
        val setup = setupAppControl(appsReturnedByScan = setOf(target))
        setup.appControl.submit(buildScanTask())
        setup.stubReQuery(toggleApp("eu.thlab.normal", enabled = true, canBeToggled = true))

        val result = setup.appControl.submit(AppControlToggleTask(targets = setOf(target.installId)))

        result shouldBe AppControlToggleTask.Result(
            enabled = setOf(target.installId),
            disabled = emptySet(),
            failed = emptySet(),
            skipped = emptySet(),
        )
    }

    @Test
    fun `a toggle the refreshed data contradicts is demoted to failed`() = runTest2 {
        // changePackageState not throwing is not evidence that the state actually changed.
        val target = toggleApp("eu.thlab.normal", enabled = false, canBeToggled = true)
        val setup = setupAppControl(appsReturnedByScan = setOf(target))
        setup.appControl.submit(buildScanTask())
        setup.stubReQuery(toggleApp("eu.thlab.normal", enabled = false, canBeToggled = true))

        val result = setup.appControl.submit(AppControlToggleTask(targets = setOf(target.installId)))

        result shouldBe AppControlToggleTask.Result(
            enabled = emptySet(),
            disabled = emptySet(),
            failed = setOf(target.installId),
            skipped = emptySet(),
        )
    }

    @Test
    fun `a toggle that cannot be verified at all is failed too`() = runTest2 {
        val target = toggleApp("eu.thlab.normal", enabled = false, canBeToggled = true)
        val setup = setupAppControl(appsReturnedByScan = setOf(target))
        setup.appControl.submit(buildScanTask())
        setup.stubReQuery()

        val result = setup.appControl.submit(AppControlToggleTask(targets = setOf(target.installId)))

        result shouldBe AppControlToggleTask.Result(
            enabled = emptySet(),
            disabled = emptySet(),
            failed = setOf(target.installId),
            skipped = emptySet(),
        )
    }

    @Test
    fun `two users of one package do not produce duplicate entries`() = runTest2 {
        // The re-query is per pkgId and returns every user, so an undeduplicated rebuild lists each
        // user twice - after which the next toggle's single{} lookup throws.
        val otherUserHandle = UserHandle2(handleId = 10)
        val first = toggleApp("eu.thlab.normal", enabled = false, canBeToggled = true)
        val second = toggleApp("eu.thlab.normal", enabled = false, canBeToggled = true, user = otherUserHandle)
        val setup = setupAppControl(useRoot = true, appsReturnedByScan = setOf(first, second))
        setup.appControl.submit(buildScanTask(includeMultiUser = true))
        setup.stubReQuery(
            toggleApp("eu.thlab.normal", enabled = true, canBeToggled = true),
            toggleApp("eu.thlab.normal", enabled = true, canBeToggled = true, user = otherUserHandle),
        )

        setup.appControl.submit(
            AppControlToggleTask(targets = setOf(first.installId, second.installId)),
        )

        val apps = setup.appControl.dataFromState()!!.apps
        apps.map { it.installId } shouldContainExactlyInAnyOrder listOf(first.installId, second.installId)
    }

    @Test
    fun `primaryInfo carries the skipped count`() = runTest2 {
        val hidden = toggleApp("eu.thlab.hidden", enabled = true, canBeToggled = false)
        val setup = setupAppControl(appsReturnedByScan = setOf(hidden))
        setup.appControl.submit(buildScanTask())

        val result = setup.appControl.submit(AppControlToggleTask(targets = setOf(hidden.installId)))

        result.primaryInfo.resolve() shouldBe "1 skipped"
    }

    @Test
    fun `primaryInfo carries every outcome of a mixed selection`() = runTest2 {
        // The list screen's snackbar renders primaryInfo alone, so a skip that only lands in
        // secondaryInfo is invisible there.
        val hidden = toggleApp("eu.thlab.hidden", enabled = true, canBeToggled = false)
        val normal = toggleApp("eu.thlab.normal", enabled = true, canBeToggled = true)
        val stubborn = toggleApp("eu.thlab.stubborn", enabled = true, canBeToggled = true)
        val setup = setupAppControl(appsReturnedByScan = setOf(hidden, normal, stubborn))
        setup.appControl.submit(buildScanTask())
        setup.stubReQuery(
            // Refreshed to the intended post-toggle state, so it stays toggled.
            toggleApp("eu.thlab.normal", enabled = false, canBeToggled = true),
            // Still reporting the pre-toggle state, so the read-back demotes it to failed.
            toggleApp("eu.thlab.stubborn", enabled = true, canBeToggled = true),
        )

        val result = setup.appControl.submit(
            AppControlToggleTask(targets = setOf(hidden.installId, normal.installId, stubborn.installId)),
        )

        result.primaryInfo.resolve() shouldBe "1 toggled, 1 failed, 1 skipped"
    }

    // ─────────────────────────── archive & restore give-up ───────────────────────────

    /**
     * Relaxed because the give-up path logs the failure and BaseTest installs a real logger that
     * walks the cause chain. Its only constructor takes a TimeoutCancellationException we can't build.
     */
    private fun automationTimeout(): AutomationTimeoutException = mockk(relaxed = true)

    private fun batchApps(count: Int): List<AppInfo> = (1..count).map { installedApp("eu.thlab.app$it") }

    private suspend fun batchSetup(
        apps: List<AppInfo>,
        useRoot: Boolean = false,
        useAdb: Boolean = false,
    ): Setup {
        val setup = setupAppControl(useRoot = useRoot, useAdb = useAdb, appsReturnedByScan = apps.toSet())
        setup.appControl.submit(buildScanTask())
        setup.stubReQuery(*apps.toTypedArray())
        return setup
    }

    private fun List<AppInfo>.asTargets(): Set<InstallId> = map { it.installId }.toSet()

    @Test
    fun `archiving gives up once the automation failure budget is spent`() = runTest2 {
        // Every target costs the user 30 seconds of a doomed accessibility interaction, so a batch
        // has to stop submitting instead of grinding through the whole selection.
        val apps = batchApps(AUTOMATION_FAILURE_LIMIT + 3)
        val setup = batchSetup(apps)
        val attempted = mutableListOf<InstallId>()
        coEvery { setup.archiver.archive(any()) } coAnswers {
            val app = firstArg<AppInfo>()
            attempted.add(app.installId)
            throw ArchiveException(installId = app.installId, cause = automationTimeout())
        }

        val error = shouldThrow<AutomationCompatibilityException> {
            setup.appControl.submit(ArchiveTask(targets = apps.asTargets()))
        }

        attempted shouldContainExactly apps.take(AUTOMATION_FAILURE_LIMIT).map { it.installId }
        coVerify(exactly = AUTOMATION_FAILURE_LIMIT) { setup.archiver.archive(any()) }
        error.suggestAdbSetup shouldBe true
    }

    @Test
    fun `giving up on archiving does not suggest ADB access when root or ADB is already usable`() = runTest2 {
        listOf(true to false, false to true).forEach { (useRoot, useAdb) ->
            val apps = batchApps(AUTOMATION_FAILURE_LIMIT)
            val setup = batchSetup(apps, useRoot = useRoot, useAdb = useAdb)
            coEvery { setup.archiver.archive(any()) } coAnswers {
                throw ArchiveException(installId = firstArg<AppInfo>().installId, cause = automationTimeout())
            }

            val error = shouldThrow<AutomationCompatibilityException> {
                setup.appControl.submit(ArchiveTask(targets = apps.asTargets()))
            }

            error.suggestAdbSetup shouldBe false
        }
    }

    @Test
    fun `successes in between do not pay the archive failure budget back`() = runTest2 {
        val apps = batchApps(AUTOMATION_FAILURE_LIMIT + 5)
        val working = setOf(apps[2].installId, apps[5].installId)
        val setup = batchSetup(apps)
        val attempted = mutableListOf<InstallId>()
        coEvery { setup.archiver.archive(any()) } coAnswers {
            val app = firstArg<AppInfo>()
            attempted.add(app.installId)
            if (!working.contains(app.installId)) {
                throw ArchiveException(installId = app.installId, cause = automationTimeout())
            }
        }

        shouldThrow<AutomationCompatibilityException> {
            setup.appControl.submit(ArchiveTask(targets = apps.asTargets()))
        }

        // The two that worked shift the give-up out by two targets, they don't prevent it.
        attempted shouldContainExactly apps
            .take(AUTOMATION_FAILURE_LIMIT + working.size)
            .map { it.installId }
    }

    @Test
    fun `archive failures that are not an unusable automation path never give up`() = runTest2 {
        // A wrapped non-automation error and a bare wrapper both say nothing about whether the
        // accessibility path works, so neither may count towards the limit.
        val apps = batchApps(AUTOMATION_FAILURE_LIMIT + 4)
        val setup = batchSetup(apps)
        var attempts = 0
        coEvery { setup.archiver.archive(any()) } coAnswers {
            val app = firstArg<AppInfo>()
            if (attempts++ % 2 == 0) {
                throw ArchiveException(installId = app.installId, cause = IllegalStateException("pm archive failed"))
            } else {
                throw ArchiveException(installId = app.installId)
            }
        }

        val result = setup.appControl.submit(ArchiveTask(targets = apps.asTargets()))

        result shouldBe ArchiveTask.Result(success = emptySet(), failed = apps.asTargets())
        coVerify(exactly = apps.size) { setup.archiver.archive(any()) }
    }

    @Test
    fun `a refresh failure after giving up on archiving is suppressed into the compatibility error`() = runTest2 {
        // The package scan can fail for its own reasons. That's a downstream symptom, the user
        // still needs to learn that their device isn't driving the accessibility service.
        val apps = batchApps(AUTOMATION_FAILURE_LIMIT)
        val setup = batchSetup(apps)
        coEvery { setup.archiver.archive(any()) } coAnswers {
            throw ArchiveException(installId = firstArg<AppInfo>().installId, cause = automationTimeout())
        }
        val refreshError = IllegalStateException("package source is unavailable")
        coEvery { setup.appScan.refresh() } throws refreshError

        val error = shouldThrow<AutomationCompatibilityException> {
            setup.appControl.submit(ArchiveTask(targets = apps.asTargets()))
        }

        error.suppressed.single() shouldBe refreshError
    }

    @Test
    fun `an archive batch without unusable failures reports what it always did`() = runTest2 {
        val apps = batchApps(3)
        val stubborn = apps[1]
        val setup = batchSetup(apps)
        coEvery { setup.archiver.archive(any()) } coAnswers {
            val app = firstArg<AppInfo>()
            if (app.installId == stubborn.installId) {
                throw ArchiveException(installId = app.installId, cause = IllegalStateException("nope"))
            }
        }

        val result = setup.appControl.submit(ArchiveTask(targets = apps.asTargets()))

        result shouldBe ArchiveTask.Result(
            success = setOf(apps[0].installId, apps[2].installId),
            failed = setOf(stubborn.installId),
        )
    }

    @Test
    fun `restoring gives up once the automation failure budget is spent`() = runTest2 {
        val apps = batchApps(AUTOMATION_FAILURE_LIMIT + 3)
        val setup = batchSetup(apps)
        val attempted = mutableListOf<InstallId>()
        coEvery { setup.restorer.restore(any()) } coAnswers {
            val app = firstArg<AppInfo>()
            attempted.add(app.installId)
            throw RestoreException(installId = app.installId, cause = automationTimeout())
        }

        val error = shouldThrow<AutomationCompatibilityException> {
            setup.appControl.submit(RestoreTask(targets = apps.asTargets()))
        }

        attempted shouldContainExactly apps.take(AUTOMATION_FAILURE_LIMIT).map { it.installId }
        error.suggestAdbSetup shouldBe true
    }

    @Test
    fun `a restore batch without unusable failures reports what it always did`() = runTest2 {
        val apps = batchApps(AUTOMATION_FAILURE_LIMIT + 2)
        val setup = batchSetup(apps)
        coEvery { setup.restorer.restore(any()) } coAnswers {
            throw RestoreException(installId = firstArg<AppInfo>().installId, cause = IllegalStateException("nope"))
        }

        val result = setup.appControl.submit(RestoreTask(targets = apps.asTargets()))

        result shouldBe RestoreTask.Result(success = emptySet(), failed = apps.asTargets())
        coVerify(exactly = apps.size) { setup.restorer.restore(any()) }
    }

    // ─────────────────────────── archive & restore unavailable ───────────────────────────

    @Test
    fun `an archive target with a disabled button is failed and unavailable, other failures only failed`() = runTest2 {
        val apps = batchApps(2)
        val (disabled, broken) = apps
        val setup = batchSetup(apps)
        coEvery { setup.archiver.archive(any()) } coAnswers {
            val app = firstArg<AppInfo>()
            val cause = when (app.installId) {
                disabled.installId -> ArchiveUnavailableException("Archive button is disabled")
                else -> IllegalStateException("nope")
            }
            throw ArchiveException(installId = app.installId, cause = cause)
        }

        val result = setup.appControl.submit(ArchiveTask(targets = apps.asTargets()))

        result shouldBe ArchiveTask.Result(
            success = emptySet(),
            failed = setOf(disabled.installId, broken.installId),
            unavailable = setOf(disabled.installId),
        )
    }

    @Test
    fun `disabled archive buttons never spend the automation failure budget`() = runTest2 {
        val apps = batchApps(AUTOMATION_FAILURE_LIMIT + 3)
        val working = apps.last()
        val disabled = apps.dropLast(1)
        val setup = batchSetup(apps)
        coEvery { setup.archiver.archive(any()) } coAnswers {
            val app = firstArg<AppInfo>()
            if (app.installId != working.installId) {
                throw ArchiveException(
                    installId = app.installId,
                    cause = ArchiveUnavailableException("Archive button is disabled"),
                )
            }
        }

        val result = setup.appControl.submit(ArchiveTask(targets = apps.asTargets()))

        result shouldBe ArchiveTask.Result(
            success = setOf(working.installId),
            failed = disabled.asTargets(),
            unavailable = disabled.asTargets(),
        )
        coVerify(exactly = apps.size) { setup.archiver.archive(any()) }
    }

    @Test
    fun `a restore target with a disabled button is failed and unavailable, other failures only failed`() = runTest2 {
        val apps = batchApps(2)
        val (disabled, broken) = apps
        val setup = batchSetup(apps)
        coEvery { setup.restorer.restore(any()) } coAnswers {
            val app = firstArg<AppInfo>()
            val cause = when (app.installId) {
                disabled.installId -> RestoreUnavailableException("Restore button is disabled")
                else -> IllegalStateException("nope")
            }
            throw RestoreException(installId = app.installId, cause = cause)
        }

        val result = setup.appControl.submit(RestoreTask(targets = apps.asTargets()))

        result shouldBe RestoreTask.Result(
            success = emptySet(),
            failed = setOf(disabled.installId, broken.installId),
            unavailable = setOf(disabled.installId),
        )
    }

    @Test
    fun `disabled restore buttons never spend the automation failure budget`() = runTest2 {
        val apps = batchApps(AUTOMATION_FAILURE_LIMIT + 3)
        val working = apps.last()
        val disabled = apps.dropLast(1)
        val setup = batchSetup(apps)
        coEvery { setup.restorer.restore(any()) } coAnswers {
            val app = firstArg<AppInfo>()
            if (app.installId != working.installId) {
                throw RestoreException(
                    installId = app.installId,
                    cause = RestoreUnavailableException("Restore button is disabled"),
                )
            }
        }

        val result = setup.appControl.submit(RestoreTask(targets = apps.asTargets()))

        result shouldBe RestoreTask.Result(
            success = setOf(working.installId),
            failed = disabled.asTargets(),
            unavailable = disabled.asTargets(),
        )
        coVerify(exactly = apps.size) { setup.restorer.restore(any()) }
    }

    // ─────────────────────────── accessibility-backed action gates ───────────────────────────

    @Test
    fun `force stop archive and restore are all unavailable without ACS root or ADB`() = runTest2 {
        // All three read the same predicate, so none of them may be offered once the accessibility
        // path is gone and no privileged backend can stand in for it. archiveEnabled is on so the
        // archive flags are not false for an unrelated reason.
        val setup = setupAppControl(useAcs = false, useRoot = false, useAdb = false, archiveEnabled = true)

        val state = setup.appControl.state.first()

        state.canForceStop shouldBe false
        state.canArchive shouldBe false
        state.canRestore shouldBe false
    }

    // ─────────────────────────── missingSetup derivation ───────────────────────────

    private fun loadingSetupModule(type: SetupModule.Type): SetupModule = mockk<SetupModule>().apply {
        every { state } returns flowOf(
            object : SetupModule.State.Loading {
                override val type = type
                override val startAt: Instant = Instant.EPOCH
            },
        )
        coJustRun { refresh() }
    }

    @Test
    fun `missingSetup is empty when all modules are complete`() = runTest2 {
        val setup = setupAppControl(canInfoActive = true, canInfoSize = true)

        setup.appControl.state.first().missingSetup shouldBe emptySet()
    }

    @Test
    fun `missingSetup lists incomplete Current modules`() = runTest2 {
        val setup = setupAppControl(
            usageStatsSetupModuleOverride = fakeSetupModule(SetupModule.Type.USAGE_STATS, complete = false),
            storageSetupModuleOverride = fakeSetupModule(SetupModule.Type.STORAGE, complete = true),
        )

        setup.appControl.state.first().missingSetup shouldBe setOf(SetupModule.Type.USAGE_STATS)

        val both = setupAppControl(
            usageStatsSetupModuleOverride = fakeSetupModule(SetupModule.Type.USAGE_STATS, complete = false),
            storageSetupModuleOverride = fakeSetupModule(SetupModule.Type.STORAGE, complete = false),
        )

        both.appControl.state.first().missingSetup shouldBe setOf(
            SetupModule.Type.USAGE_STATS,
            SetupModule.Type.STORAGE,
        )
    }

    @Test
    fun `missingSetup ignores modules that are still Loading`() = runTest2 {
        // Loading must not count as missing, otherwise the UI would flash setup-required
        // dialogs during startup before the module state has resolved.
        val setup = setupAppControl(
            usageStatsSetupModuleOverride = loadingSetupModule(SetupModule.Type.USAGE_STATS),
            storageSetupModuleOverride = fakeSetupModule(SetupModule.Type.STORAGE, complete = false),
        )

        setup.appControl.state.first().missingSetup shouldBe setOf(SetupModule.Type.STORAGE)
    }
}
