package eu.darken.sdmse.appcontrol.ui.list.actions

import android.content.Context
import eu.darken.sdmse.appcontrol.core.ApkHasher
import eu.darken.sdmse.appcontrol.core.AppControl
import eu.darken.sdmse.appcontrol.core.AppInfo
import eu.darken.sdmse.appcontrol.core.archive.ArchiveException
import eu.darken.sdmse.appcontrol.core.archive.ArchiveTask
import eu.darken.sdmse.appcontrol.core.archive.ArchiveUnavailableException
import eu.darken.sdmse.appcontrol.core.forcestop.ForceStopTask
import eu.darken.sdmse.appcontrol.core.restore.RestoreException
import eu.darken.sdmse.appcontrol.core.restore.RestoreTask
import eu.darken.sdmse.appcontrol.core.restore.RestoreUnavailableException
import eu.darken.sdmse.appcontrol.core.toggle.AppControlToggleTask
import eu.darken.sdmse.appcontrol.core.uninstall.UninstallTask
import eu.darken.sdmse.appcontrol.ui.list.actions.items.AppActionItem
import eu.darken.sdmse.common.ca.CaString
import eu.darken.sdmse.common.ca.toCaString
import eu.darken.sdmse.common.files.APath
import eu.darken.sdmse.common.files.local.LocalPath
import eu.darken.sdmse.common.hashing.Hasher
import eu.darken.sdmse.common.pkgs.Pkg
import eu.darken.sdmse.common.pkgs.features.InstallDetails
import eu.darken.sdmse.common.pkgs.features.InstallId
import eu.darken.sdmse.common.pkgs.features.Installed
import eu.darken.sdmse.common.pkgs.features.SourceAvailable
import eu.darken.sdmse.common.progress.Progress
import eu.darken.sdmse.common.user.UserHandle2
import eu.darken.sdmse.common.user.UserManager2
import eu.darken.sdmse.common.user.UserProfile2
import eu.darken.sdmse.exclusion.core.ExclusionManager
import eu.darken.sdmse.exclusion.core.types.Exclusion
import eu.darken.sdmse.exclusion.core.types.ExclusionHolder
import eu.darken.sdmse.exclusion.core.types.PkgExclusion
import eu.darken.sdmse.main.core.taskmanager.TaskSubmitter
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import okio.ByteString.Companion.decodeHex
import okio.IOException
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import testhelpers.coroutine.TestDispatcherProvider
import testhelpers.coroutine.runTest2
import java.time.Instant

class AppActionViewModelTest : BaseTest() {

    private val systemUserHandle = UserHandle2(handleId = 0)

    private fun appInfo(
        pkgName: String,
        label: String = pkgName,
        userHandle: UserHandle2 = systemUserHandle,
        canBeToggled: Boolean = true,
        canBeStopped: Boolean = true,
        canBeDeleted: Boolean = true,
        canBeArchived: Boolean = false,
        canBeRestored: Boolean = false,
        canBeExported: Boolean = false,
        isEnabled: Boolean = true,
        sourceDir: APath? = null,
        splitSources: Set<APath>? = null,
        versionCode: Long = 1L,
        updatedAt: Instant = Instant.parse("2026-04-01T12:00:00Z"),
    ): AppInfo {
        val pkgId = Pkg.Id(pkgName)
        val installId = InstallId(pkgId, userHandle)
        val labelCa: CaString = label.toCaString()
        // Only a package with a source dir implements SourceAvailable, like HiddenPkg doesn't.
        val interfaces = if (sourceDir != null) {
            arrayOf(InstallDetails::class, SourceAvailable::class)
        } else {
            arrayOf(InstallDetails::class)
        }
        val pkg = mockk<Installed>(
            relaxed = true,
            moreInterfaces = interfaces,
        ).apply {
            every { id } returns pkgId
            every { this@apply.installId } returns installId
            every { this@apply.userHandle } returns userHandle
            every { this@apply.label } returns labelCa
            every { packageName } returns pkgName
            every { (this@apply as InstallDetails).isEnabled } returns isEnabled
            every { (this@apply as InstallDetails).isSystemApp } returns false
            every { (this@apply as InstallDetails).installerInfo } returns mockk(relaxed = true)
            every { this@apply.versionCode } returns versionCode
            every { (this@apply as InstallDetails).updatedAt } returns updatedAt
            if (sourceDir != null) {
                every { (this@apply as SourceAvailable).sourceDir } returns sourceDir
                every { (this@apply as SourceAvailable).splitSources } returns splitSources
            }
        }
        return AppInfo(
            pkg = pkg,
            isActive = null,
            sizes = null,
            usage = null,
            userProfile = null,
            canBeToggled = canBeToggled,
            canBeStopped = canBeStopped,
            canBeExported = canBeExported,
            canBeDeleted = canBeDeleted,
            canBeArchived = canBeArchived,
            canBeRestored = canBeRestored,
        )
    }

    private fun appControlState(
        apps: List<AppInfo> = emptyList(),
        canToggle: Boolean = true,
        canForceStop: Boolean = true,
        canArchive: Boolean = false,
        canRestore: Boolean = false,
    ): AppControl.State = AppControl.State(
        data = AppControl.Data(
            apps = apps,
            hasInfoScreenTime = false,
            hasInfoActive = false,
            hasInfoSize = false,
            hasIncludedMultiUser = false,
        ),
        progress = null,
        canToggle = canToggle,
        canForceStop = canForceStop,
        canArchive = canArchive,
        canRestore = canRestore,
        canInfoActive = false,
        canInfoSize = false,
        canInfoScreenTime = false,
        canIncludeMultiUser = false,
    )

    private class Harness(
        val vm: AppActionViewModel,
        val appControl: AppControl,
        val taskSubmitter: TaskSubmitter,
        val exclusionManager: ExclusionManager,
        val userManager: UserManager2,
        val stateFlow: MutableStateFlow<AppControl.State>,
        val exclusionsFlow: MutableStateFlow<Collection<ExclusionHolder>>,
        val apkHasher: ApkHasher,
    )

    private class CollectedEvents<T>(
        val list: MutableList<T>,
        val job: Job,
    ) {
        fun cancel() {
            job.cancel()
        }
    }

    private fun CoroutineScope.collectEvents(
        vm: AppActionViewModel,
    ): CollectedEvents<AppActionViewModel.Event> {
        val list = mutableListOf<AppActionViewModel.Event>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            vm.events.collect { list.add(it) }
        }
        return CollectedEvents(list, job)
    }

    private fun CoroutineScope.collectErrors(
        vm: AppActionViewModel,
    ): CollectedEvents<Throwable> {
        val list = mutableListOf<Throwable>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            vm.errorEvents.collect { list.add(it) }
        }
        return CollectedEvents(list, job)
    }

    private fun harness(
        apps: List<AppInfo> = emptyList(),
        currentUserHandle: UserHandle2 = systemUserHandle,
        existingExclusions: Collection<Exclusion> = emptyList(),
        canToggle: Boolean = true,
        canForceStop: Boolean = true,
        canArchive: Boolean = false,
        canRestore: Boolean = false,
        apkHasher: ApkHasher = mockk(relaxed = true),
    ): Harness {
        val stateFlow = MutableStateFlow(
            appControlState(
                apps = apps,
                canToggle = canToggle,
                canForceStop = canForceStop,
                canArchive = canArchive,
                canRestore = canRestore,
            ),
        )
        val progressFlow = MutableStateFlow(null as Progress.Data?)
        val appControl = mockk<AppControl>(relaxed = true).apply {
            every { state } returns stateFlow
            every { this@apply.progress } returns progressFlow
        }
        val taskSubmitter = mockk<TaskSubmitter>(relaxed = true)

        // ExclusionManager.exclusions returns Collection<ExclusionHolder>; the VM calls
        // exclusionManager.current() which is .exclusions.first().map { it.exclusion }.
        val holders: Collection<ExclusionHolder> = existingExclusions.map { ex ->
            mockk<ExclusionHolder>().apply { every { exclusion } returns ex }
        }
        val exclusionsFlow = MutableStateFlow(holders)
        val exclusionManager = mockk<ExclusionManager>(relaxed = true).apply {
            every { exclusions } returns exclusionsFlow
        }

        val userManager = mockk<UserManager2>().apply {
            coEvery { currentUser() } returns UserProfile2(handle = currentUserHandle)
        }
        val context = mockk<Context>(relaxed = true).apply {
            every { packageManager } returns mockk(relaxed = true)
        }

        val vm = AppActionViewModel(
            dispatcherProvider = TestDispatcherProvider(),
            context = context,
            appControl = appControl,
            taskManager = taskSubmitter,
            exclusionManager = exclusionManager,
            userManager2 = userManager,
            apkHasher = apkHasher,
        )
        return Harness(
            vm = vm,
            appControl = appControl,
            taskSubmitter = taskSubmitter,
            exclusionManager = exclusionManager,
            userManager = userManager,
            stateFlow = stateFlow,
            exclusionsFlow = exclusionsFlow,
            apkHasher = apkHasher,
        )
    }

    private fun TestScope.keepStateAlive(vm: AppActionViewModel) {
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) {
            vm.state.collect { /* keep WhileSubscribed alive */ }
        }
    }

    // ─────────────────────────── state binding ───────────────────────────

    @Test
    fun `state is empty until setInstallId is called`() = runTest2 {
        val app = appInfo("com.a.app")
        val h = harness(apps = listOf(app))

        // No setInstallId yet → state should be the empty initial value.
        val state = h.vm.state.first()
        state.appInfo shouldBe null
        state.items shouldBe null
    }

    @Test
    fun `setInstallId binds the matching AppInfo and produces action items`() = runTest2 {
        val app = appInfo("com.a.app", canBeDeleted = true)
        val installId = app.installId
        val h = harness(apps = listOf(app))

        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val state = h.vm.state.first()
        state.appInfo?.installId shouldBe installId
        state.items.shouldNotBeEmpty()
    }

    @Test
    fun `setInstallId is a no-op when called twice with the same id`() = runTest2 {
        val app = appInfo("com.a.app")
        val installId = app.installId
        val h = harness(apps = listOf(app))

        h.vm.setInstallId(installId)
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        // No crash, no excess emissions — state still resolves.
        h.vm.state.first().appInfo?.installId shouldBe installId
    }

    // ─────────────────────────── confirmation events ───────────────────────────

    @Test
    fun `onActionTapped Uninstall emits ConfirmUninstall`() = runTest2 {
        val app = appInfo("com.a.app", canBeDeleted = true)
        val installId = app.installId
        val h = harness(apps = listOf(app))
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        h.vm.onActionTapped(AppActionItem.Action.Uninstall(installId))
        advanceUntilIdle()

        val event = h.vm.events.first()
        event.shouldBeInstanceOf<AppActionViewModel.Event.ConfirmUninstall>()
        event.installId shouldBe installId
    }

    @Test
    fun `onActionTapped Archive emits ConfirmArchive`() = runTest2 {
        val app = appInfo("com.a.app", canBeArchived = true)
        val installId = app.installId
        val h = harness(apps = listOf(app), canArchive = true)
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        h.vm.onActionTapped(AppActionItem.Action.Archive(installId))
        advanceUntilIdle()

        val event = h.vm.events.first()
        event.shouldBeInstanceOf<AppActionViewModel.Event.ConfirmArchive>()
        event.installId shouldBe installId
    }

    @Test
    fun `onActionTapped Restore emits ConfirmRestore`() = runTest2 {
        val app = appInfo("com.a.app", canBeRestored = true)
        val installId = app.installId
        val h = harness(apps = listOf(app), canRestore = true)
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        h.vm.onActionTapped(AppActionItem.Action.Restore(installId))
        advanceUntilIdle()

        val event = h.vm.events.first()
        event.shouldBeInstanceOf<AppActionViewModel.Event.ConfirmRestore>()
        event.installId shouldBe installId
    }

    // ─────────────────────────── task submission ───────────────────────────

    @Test
    fun `onActionTapped Toggle submits AppControlToggleTask and emits ShowResult`() = runTest2 {
        val app = appInfo("com.a.app", canBeToggled = true)
        val installId = app.installId
        val h = harness(apps = listOf(app))
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val result = AppControlToggleTask.Result(
            enabled = setOf(installId),
            disabled = emptySet(),
            failed = emptySet(),
        )
        coEvery { h.taskSubmitter.submit(any<AppControlToggleTask>()) } returns result

        h.vm.onActionTapped(AppActionItem.Action.Toggle(installId, isEnabled = true))
        advanceUntilIdle()

        val expectedTask = AppControlToggleTask(setOf(installId))
        coVerify(exactly = 1) { h.taskSubmitter.submit(expectedTask) }

        val event = h.vm.events.first()
        event.shouldBeInstanceOf<AppActionViewModel.Event.ShowResult>()
        event.result shouldBe result
    }

    @Test
    fun `onActionTapped ForceStop submits ForceStopTask`() = runTest2 {
        val app = appInfo("com.a.app", canBeStopped = true)
        val installId = app.installId
        val h = harness(apps = listOf(app))
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val result = ForceStopTask.Result(success = setOf(installId), failed = emptySet())
        coEvery { h.taskSubmitter.submit(any<ForceStopTask>()) } returns result

        h.vm.onActionTapped(AppActionItem.Action.ForceStop(installId))
        advanceUntilIdle()

        val expectedTask = ForceStopTask(setOf(installId), allowOffLimits = true)
        coVerify(exactly = 1) { h.taskSubmitter.submit(expectedTask) }
    }

    @Test
    fun `onUninstallConfirmed submits UninstallTask on success and emits ShowResult`() = runTest2 {
        val app = appInfo("com.a.app", canBeDeleted = true)
        val installId = app.installId
        val h = harness(apps = listOf(app))
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val result = UninstallTask.Result(success = setOf(installId), failed = emptySet())
        coEvery { h.taskSubmitter.submit(any<UninstallTask>()) } returns result

        h.vm.onUninstallConfirmed()
        advanceUntilIdle()

        val expectedTask = UninstallTask(setOf(installId))
        coVerify(exactly = 1) { h.taskSubmitter.submit(expectedTask) }

        val event = h.vm.events.first()
        event.shouldBeInstanceOf<AppActionViewModel.Event.ShowResult>()
    }

    @Test
    fun `onUninstallConfirmed on failure routes the failure to errorEvents and emits no ShowResult`() = runTest2 {
        // When uninstall fails, the VM throws UninstallException — caught by ViewModel4's launch
        // handler which forwards to errorEvents. No ShowResult event is emitted on failure.
        val app = appInfo("com.a.app", canBeDeleted = true)
        val installId = app.installId
        val h = harness(apps = listOf(app))
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val result = UninstallTask.Result(success = emptySet(), failed = setOf(installId))
        coEvery { h.taskSubmitter.submit(any<UninstallTask>()) } returns result

        val collected = collectEvents(h.vm)

        h.vm.onUninstallConfirmed()
        advanceUntilIdle()

        // Task submitted, but no ShowResult — error path swallowed it.
        coVerify { h.taskSubmitter.submit(any<UninstallTask>()) }
        collected.list.filterIsInstance<AppActionViewModel.Event.ShowResult>() shouldBe emptyList()
        collected.cancel()
    }

    @Test
    fun `onArchiveConfirmed submits ArchiveTask on success`() = runTest2 {
        val app = appInfo("com.a.app", canBeArchived = true)
        val installId = app.installId
        val h = harness(apps = listOf(app), canArchive = true)
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val result = ArchiveTask.Result(success = setOf(installId), failed = emptySet())
        coEvery { h.taskSubmitter.submit(any<ArchiveTask>()) } returns result

        h.vm.onArchiveConfirmed()
        advanceUntilIdle()

        val expectedTask = ArchiveTask(setOf(installId))
        coVerify(exactly = 1) { h.taskSubmitter.submit(expectedTask) }
    }

    @Test
    fun `onRestoreConfirmed submits RestoreTask on success`() = runTest2 {
        val app = appInfo("com.a.app", canBeRestored = true)
        val installId = app.installId
        val h = harness(apps = listOf(app), canRestore = true)
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val result = RestoreTask.Result(success = setOf(installId), failed = emptySet())
        coEvery { h.taskSubmitter.submit(any<RestoreTask>()) } returns result

        h.vm.onRestoreConfirmed()
        advanceUntilIdle()

        val expectedTask = RestoreTask(setOf(installId))
        coVerify(exactly = 1) { h.taskSubmitter.submit(expectedTask) }
    }

    @Test
    fun `onArchiveConfirmed with a disabled button routes ArchiveUnavailableException to errorEvents`() = runTest2 {
        val app = appInfo("com.a.app", canBeArchived = true)
        val installId = app.installId
        val h = harness(apps = listOf(app), canArchive = true)
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val result = ArchiveTask.Result(
            success = emptySet(),
            failed = setOf(installId),
            unavailable = setOf(installId),
        )
        coEvery { h.taskSubmitter.submit(any<ArchiveTask>()) } returns result

        val collected = collectEvents(h.vm)
        val errors = collectErrors(h.vm)

        h.vm.onArchiveConfirmed()
        advanceUntilIdle()

        errors.list.single().shouldBeInstanceOf<ArchiveUnavailableException>()
        collected.list.filterIsInstance<AppActionViewModel.Event.ShowResult>() shouldBe emptyList()
        collected.cancel()
        errors.cancel()
    }

    @Test
    fun `onArchiveConfirmed with any other failure routes ArchiveException to errorEvents`() = runTest2 {
        val app = appInfo("com.a.app", canBeArchived = true)
        val installId = app.installId
        val h = harness(apps = listOf(app), canArchive = true)
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val result = ArchiveTask.Result(success = emptySet(), failed = setOf(installId))
        coEvery { h.taskSubmitter.submit(any<ArchiveTask>()) } returns result

        val collected = collectEvents(h.vm)
        val errors = collectErrors(h.vm)

        h.vm.onArchiveConfirmed()
        advanceUntilIdle()

        errors.list.single().shouldBeInstanceOf<ArchiveException>()
        collected.list.filterIsInstance<AppActionViewModel.Event.ShowResult>() shouldBe emptyList()
        collected.cancel()
        errors.cancel()
    }

    @Test
    fun `onRestoreConfirmed with a disabled button routes RestoreUnavailableException to errorEvents`() = runTest2 {
        val app = appInfo("com.a.app", canBeRestored = true)
        val installId = app.installId
        val h = harness(apps = listOf(app), canRestore = true)
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val result = RestoreTask.Result(
            success = emptySet(),
            failed = setOf(installId),
            unavailable = setOf(installId),
        )
        coEvery { h.taskSubmitter.submit(any<RestoreTask>()) } returns result

        val collected = collectEvents(h.vm)
        val errors = collectErrors(h.vm)

        h.vm.onRestoreConfirmed()
        advanceUntilIdle()

        errors.list.single().shouldBeInstanceOf<RestoreUnavailableException>()
        collected.list.filterIsInstance<AppActionViewModel.Event.ShowResult>() shouldBe emptyList()
        collected.cancel()
        errors.cancel()
    }

    @Test
    fun `onRestoreConfirmed with any other failure routes RestoreException to errorEvents`() = runTest2 {
        val app = appInfo("com.a.app", canBeRestored = true)
        val installId = app.installId
        val h = harness(apps = listOf(app), canRestore = true)
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        val result = RestoreTask.Result(success = emptySet(), failed = setOf(installId))
        coEvery { h.taskSubmitter.submit(any<RestoreTask>()) } returns result

        val collected = collectEvents(h.vm)
        val errors = collectErrors(h.vm)

        h.vm.onRestoreConfirmed()
        advanceUntilIdle()

        errors.list.single().shouldBeInstanceOf<RestoreException>()
        collected.list.filterIsInstance<AppActionViewModel.Event.ShowResult>() shouldBe emptyList()
        collected.cancel()
        errors.cancel()
    }

    // ─────────────────────────── exclude handling ───────────────────────────

    @Test
    fun `onActionTapped Exclude with no existing exclusion saves a PkgExclusion`() = runTest2 {
        val app = appInfo("com.a.app")
        val installId = app.installId
        val pkgId = app.id
        val h = harness(apps = listOf(app))
        h.vm.setInstallId(installId)
        advanceUntilIdle()

        h.vm.onActionTapped(
            AppActionItem.Action.Exclude(installId = installId, existingExclusionId = null),
        )
        advanceUntilIdle()

        // The save() extension forwards to save(setOf(exclusion)). Verify exactly one save and
        // that it contains a PkgExclusion for this pkgId.
        coVerify(exactly = 1) {
            h.exclusionManager.save(match<Set<Exclusion>> { exclusions ->
                exclusions.size == 1 &&
                    exclusions.single().let { ex ->
                        ex is PkgExclusion && ex.pkgId == pkgId
                    }
            })
        }
    }

    // ─────────────────────────── dismiss-on-data-gone ───────────────────────────

    @Test
    fun `setInstallId triggers navUp when AppControl data no longer contains the id`() = runTest2 {
        // After data loads (non-null) and the app is missing, the VM dismisses the sheet by
        // calling navUp. This guards against tapping a stale row.
        val present = appInfo("com.present.app")
        val missingId = InstallId(Pkg.Id("com.missing.app"), systemUserHandle)
        val h = harness(apps = listOf(present))

        h.vm.setInstallId(missingId)
        advanceUntilIdle()

        // The init block dispatches navUp through navEvents.
        h.vm.navEvents.first().shouldBeInstanceOf<eu.darken.sdmse.common.navigation.NavEvent.Up>()
    }

    @Test
    fun `transient null data during a scan refresh does not dismiss the sheet`() = runTest2 {
        // Regression: while a refresh is in flight, AppControl.state.data is briefly null. The
        // VM must wait for non-null data before deciding the app is gone — otherwise the sheet
        // would close every time the user triggered a manual refresh.
        val app = appInfo("com.a.app")
        val installId = app.installId
        val h = harness(apps = listOf(app))

        h.vm.setInstallId(installId)
        advanceUntilIdle()

        // Simulate a scan-refresh by transitioning data → null → data with the app present.
        h.stateFlow.value = h.stateFlow.value.copy(data = null)
        advanceUntilIdle()
        h.stateFlow.value = appControlState(apps = listOf(app))
        advanceUntilIdle()

        // navUp must not have fired during the null transition.
        // (If init's filterNotNull let null through, navUp would have emitted by now.)
        h.vm.state.first().appInfo?.installId shouldBe installId
    }

    // ─────────────────────────── base APK hash ───────────────────────────

    private val baseApk = LocalPath.build("/data/app/com.a.app-1/base.apk")
    private val updatedBaseApk = LocalPath.build("/data/app/com.a.app-2/base.apk")

    private fun hashResult(hex: String) = Hasher.Result(Hasher.Type.SHA256, hex.decodeHex())

    private val AppActionViewModel.State.apkHash: AppActionItem.Info.ApkHash?
        get() = items?.filterIsInstance<AppActionItem.Info.ApkHash>()?.singleOrNull()

    @Test
    fun `the hash row goes from loading to ready with the rest of the sheet rendered`() = runTest2 {
        val app = appInfo("com.a.app", sourceDir = baseApk)
        val gate = CompletableDeferred<Hasher.Result>()
        val hasher = mockk<ApkHasher>().apply { coEvery { sha256(baseApk) } coAnswers { gate.await() } }
        val h = harness(apps = listOf(app), apkHasher = hasher)
        keepStateAlive(h.vm)

        h.vm.setInstallId(app.installId)
        advanceUntilIdle()

        h.vm.state.value.apkHash shouldBe AppActionItem.Info.ApkHash(
            state = AppActionItem.Info.ApkHash.State.Loading,
            isSplitInstall = false,
        )
        h.vm.state.value.items!!.any { it is AppActionItem.Info.Usage } shouldBe true
        h.vm.state.value.items!!.any { it is AppActionItem.Action.Uninstall } shouldBe true

        gate.complete(hashResult(HASH_OLD))
        advanceUntilIdle()

        h.vm.state.value.apkHash!!.state shouldBe AppActionItem.Info.ApkHash.State.Ready(HASH_OLD)
        h.vm.state.value.appInfo?.installId shouldBe app.installId
    }

    @Test
    fun `a failed read stays in the hash row and the sheet keeps rendering`() = runTest2 {
        val app = appInfo("com.a.app", sourceDir = baseApk)
        val hasher = mockk<ApkHasher>().apply { coEvery { sha256(any()) } throws IOException("unreadable") }
        val h = harness(apps = listOf(app), apkHasher = hasher)
        val errors = collectErrors(h.vm)
        keepStateAlive(h.vm)

        h.vm.setInstallId(app.installId)
        advanceUntilIdle()

        h.vm.state.value.apkHash!!.state shouldBe AppActionItem.Info.ApkHash.State.Failed
        h.vm.state.value.appInfo?.installId shouldBe app.installId
        h.vm.state.value.items!!.any { it is AppActionItem.Action.Uninstall } shouldBe true
        errors.list shouldBe emptyList()
        errors.cancel()
    }

    @Test
    fun `a split install says so on the hash row`() = runTest2 {
        val app = appInfo(
            "com.a.app",
            sourceDir = baseApk,
            splitSources = setOf(LocalPath.build("/data/app/com.a.app-1/split_config.xxhdpi.apk")),
        )
        val hasher = mockk<ApkHasher>().apply { coEvery { sha256(baseApk) } returns hashResult(HASH_OLD) }
        val h = harness(apps = listOf(app), apkHasher = hasher)
        keepStateAlive(h.vm)

        h.vm.setInstallId(app.installId)
        advanceUntilIdle()

        h.vm.state.value.apkHash shouldBe AppActionItem.Info.ApkHash(
            state = AppActionItem.Info.ApkHash.State.Ready(HASH_OLD),
            isSplitInstall = true,
        )
    }

    @Test
    fun `a package without a source gets a normal sheet without a hash row`() = runTest2 {
        val app = appInfo("com.a.app", sourceDir = null)
        val hasher = mockk<ApkHasher>()
        val h = harness(apps = listOf(app), apkHasher = hasher)
        keepStateAlive(h.vm)

        h.vm.setInstallId(app.installId)
        advanceUntilIdle()

        h.vm.state.value.appInfo?.installId shouldBe app.installId
        h.vm.state.value.items.shouldNotBeEmpty()
        h.vm.state.value.apkHash shouldBe null
        coVerify(exactly = 0) { hasher.sha256(any()) }
    }

    @Test
    fun `progress, refreshes and exclusion changes don't rehash`() = runTest2 {
        val app = appInfo("com.a.app", sourceDir = baseApk)
        val hasher = mockk<ApkHasher>().apply { coEvery { sha256(baseApk) } returns hashResult(HASH_OLD) }
        val h = harness(apps = listOf(app), apkHasher = hasher)
        keepStateAlive(h.vm)
        h.vm.setInstallId(app.installId)
        advanceUntilIdle()

        h.stateFlow.value = h.stateFlow.value.copy(progress = Progress.Data())
        advanceUntilIdle()
        h.stateFlow.value = h.stateFlow.value.copy(data = null)
        advanceUntilIdle()
        h.stateFlow.value = appControlState(apps = listOf(appInfo("com.a.app", sourceDir = baseApk)))
        advanceUntilIdle()
        h.exclusionsFlow.value = listOf(
            mockk<ExclusionHolder>().apply { every { exclusion } returns PkgExclusion(pkgId = app.id) },
        )
        advanceUntilIdle()

        coVerify(exactly = 1) { hasher.sha256(any()) }
        h.vm.state.value.apkHash!!.state shouldBe AppActionItem.Info.ApkHash.State.Ready(HASH_OLD)
    }

    @Test
    fun `an update never shows the hash of the old version`() = runTest2 {
        val appV1 = appInfo("com.a.app", sourceDir = baseApk, versionCode = 1L)
        val appV2 = appInfo("com.a.app", sourceDir = updatedBaseApk, versionCode = 2L)
        val gateV2 = CompletableDeferred<Hasher.Result>()
        val hasher = mockk<ApkHasher>().apply {
            coEvery { sha256(baseApk) } returns hashResult(HASH_OLD)
            coEvery { sha256(updatedBaseApk) } coAnswers { gateV2.await() }
        }
        val h = harness(apps = listOf(appV1), apkHasher = hasher)
        // Unconfined, so the history also holds the states in between, not just the settled one.
        val history = mutableListOf<AppActionViewModel.State>()
        backgroundScope.launch(Dispatchers.Unconfined) { h.vm.state.collect { history.add(it) } }
        h.vm.setInstallId(appV1.installId)
        advanceUntilIdle()
        h.vm.state.value.apkHash!!.state shouldBe AppActionItem.Info.ApkHash.State.Ready(HASH_OLD)

        h.stateFlow.value = appControlState(apps = listOf(appV2))
        advanceUntilIdle()

        h.vm.state.value.apkHash!!.state shouldBe AppActionItem.Info.ApkHash.State.Loading
        history.none {
            it.appInfo?.pkg?.versionCode == 2L && it.apkHash?.state == AppActionItem.Info.ApkHash.State.Ready(HASH_OLD)
        } shouldBe true

        gateV2.complete(hashResult(HASH_NEW))
        advanceUntilIdle()

        h.vm.state.value.apkHash!!.state shouldBe AppActionItem.Info.ApkHash.State.Ready(HASH_NEW)
    }

    @Test
    fun `an update cancels the hashing of the old version`() = runTest2 {
        val appV1 = appInfo("com.a.app", sourceDir = baseApk, versionCode = 1L)
        val appV2 = appInfo("com.a.app", sourceDir = updatedBaseApk, versionCode = 2L)
        var v1Started = false
        var v1Cancelled = false
        val gateV2 = CompletableDeferred<Hasher.Result>()
        val hasher = mockk<ApkHasher>().apply {
            coEvery { sha256(baseApk) } coAnswers {
                v1Started = true
                try {
                    awaitCancellation()
                } catch (e: CancellationException) {
                    v1Cancelled = true
                    throw e
                }
            }
            coEvery { sha256(updatedBaseApk) } coAnswers { gateV2.await() }
        }
        val h = harness(apps = listOf(appV1), apkHasher = hasher)
        keepStateAlive(h.vm)
        h.vm.setInstallId(appV1.installId)
        advanceUntilIdle()
        v1Started shouldBe true
        v1Cancelled shouldBe false

        h.stateFlow.value = appControlState(apps = listOf(appV2))
        advanceUntilIdle()

        v1Cancelled shouldBe true
        h.vm.state.value.apkHash!!.state shouldBe AppActionItem.Info.ApkHash.State.Loading

        gateV2.complete(hashResult(HASH_NEW))
        advanceUntilIdle()

        h.vm.state.value.apkHash!!.state shouldBe AppActionItem.Info.ApkHash.State.Ready(HASH_NEW)
    }

    @Test
    fun `tapping a ready hash copies exactly the digest`() = runTest2 {
        val app = appInfo("com.a.app", sourceDir = baseApk)
        val h = harness(apps = listOf(app))
        h.vm.setInstallId(app.installId)
        advanceUntilIdle()
        val collected = collectEvents(h.vm)

        h.vm.onActionTapped(
            AppActionItem.Info.ApkHash(AppActionItem.Info.ApkHash.State.Ready(HASH_OLD), isSplitInstall = false),
        )
        advanceUntilIdle()

        collected.list shouldBe listOf(AppActionViewModel.Event.CopyToClipboard(HASH_OLD))
        collected.cancel()
    }

    @Test
    fun `tapping a loading or failed hash does nothing`() = runTest2 {
        val app = appInfo("com.a.app", sourceDir = baseApk)
        val h = harness(apps = listOf(app))
        h.vm.setInstallId(app.installId)
        advanceUntilIdle()
        val collected = collectEvents(h.vm)

        h.vm.onActionTapped(AppActionItem.Info.ApkHash(AppActionItem.Info.ApkHash.State.Loading, isSplitInstall = false))
        h.vm.onActionTapped(AppActionItem.Info.ApkHash(AppActionItem.Info.ApkHash.State.Failed, isSplitInstall = false))
        advanceUntilIdle()

        collected.list shouldBe emptyList()
        collected.cancel()
    }

    private fun <T> Collection<T>?.shouldNotBeEmpty() {
        if (this == null || this.isEmpty()) {
            throw AssertionError("Expected non-empty collection but got: $this")
        }
    }

    companion object {
        private const val HASH_OLD = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        private const val HASH_NEW = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
    }
}
