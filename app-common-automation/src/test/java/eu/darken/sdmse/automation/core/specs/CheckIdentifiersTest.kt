package eu.darken.sdmse.automation.core.specs

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import eu.darken.sdmse.automation.R
import eu.darken.sdmse.automation.core.AutomationHost
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.common.ca.toCaString
import eu.darken.sdmse.common.funnel.IPCFunnel
import eu.darken.sdmse.common.pkgs.features.Installed
import eu.darken.sdmse.common.pkgs.toPkgId
import eu.darken.sdmse.common.progress.Progress
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import testhelpers.BaseTest
import testhelpers.TestApplication
import testhelpers.coroutine.TestDispatcherProvider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class CheckIdentifiersTest : BaseTest() {

    private val appContext: Context = ApplicationProvider.getApplicationContext()
    private val ipcFunnel = IPCFunnel(appContext, TestDispatcherProvider())

    private val targetPkg = "com.example.target".toPkgId()

    private val specGen = object : SpecGenerator {
        override val tag = "Test"
        override suspend fun isResponsible(pkg: Installed) = false
    }

    private fun node(
        text: String?,
        vararg children: ACSNodeInfo,
        viewId: String? = null,
    ): ACSNodeInfo = mockk(relaxed = true) {
        every { this@mockk.text } returns text
        every { viewIdResourceName } returns viewId
        every { packageName } returns "com.android.settings"
        every { childCount } returns children.size
        every { getChild(any()) } returns null
        children.forEachIndexed { index, child ->
            every { getChild(index) } returns child
        }
    }

    private fun stepContext(): StepContext {
        val context = object : AutomationExplorer.Context {
            override val host: AutomationHost = mockk(relaxed = true)
            override val androidContext: Context = appContext
            override val progress: Flow<Progress.Data?> = emptyFlow()
            override fun updateProgress(update: (Progress.Data?) -> Progress.Data?) {}
        }
        return StepContext(hostContext = context, tag = "Test", stepAttempts = 0)
    }

    private fun pkgInfo(label: String?, appInfo: ApplicationInfo?): Installed = mockk(relaxed = true) {
        every { id } returns targetPkg
        every { packageName } returns targetPkg.name
        every { this@mockk.label } returns label?.toCaString()
        every { applicationInfo } returns appInfo
    }

    private suspend fun check(
        label: String?,
        root: ACSNodeInfo,
        appInfo: ApplicationInfo? = null,
        funnel: IPCFunnel = ipcFunnel,
    ): Boolean {
        val check = with(specGen) { checkIdentifiers(funnel, pkgInfo(label, appInfo)) }
        return check(stepContext(), root)
    }

    private fun appInfo(label: String? = null, labelRes: Int = 0) = ApplicationInfo().apply {
        packageName = targetPkg.name
        className = "com.example.target.TargetApplication"
        nonLocalizedLabel = label
        this.labelRes = labelRes
    }

    private fun funnelOver(pm: PackageManager) = IPCFunnel(
        object : ContextWrapper(appContext) {
            override fun getPackageManager(): PackageManager = pm
        },
        TestDispatcherProvider(),
    )

    private fun packageManager(
        byName: ApplicationInfo? = null,
        resources: () -> Resources = { appContext.resources },
    ): PackageManager = mockk {
        every { getPackageInfo(targetPkg.name, any<Int>()) } throws PackageManager.NameNotFoundException()
        if (byName != null) {
            every { getApplicationInfo(targetPkg.name, any<Int>()) } returns byName
        } else {
            every { getApplicationInfo(targetPkg.name, any<Int>()) } throws PackageManager.NameNotFoundException()
        }
        every { getLaunchIntentForPackage(targetPkg.name) } returns null
        every { getResourcesForApplication(any<ApplicationInfo>()) } answers { resources() }
    }

    private val resLabel: String
        get() = appContext.getString(R.string.automation_active_title)

    private fun settingsPage(vararg texts: String?): ACSNodeInfo = node(
        null,
        node("App info"),
        *texts.map { node(it) }.toTypedArray(),
        node("Storage & cache"),
    )

    private fun header(text: String): ACSNodeInfo = node(text, viewId = "com.android.settings:id/entity_header_title")

    private fun headerPage(text: String): ACSNodeInfo = node(
        null,
        node("App info"),
        header(text),
        node("Storage & cache"),
    )

    @Test
    fun `label with a line break matches a node with a space`() = runTest {
        check("Reminder\nFLEX", settingsPage("Reminder FLEX")) shouldBe true
    }

    @Test
    fun `identical label matches`() = runTest {
        check("Reminder FLEX", settingsPage("Reminder FLEX")) shouldBe true
    }

    @Test
    fun `label with a line break does not match a different app`() = runTest {
        check("Reminder\nFLEX", settingsPage("Other App")) shouldBe false
    }

    @Test
    fun `whitespace-only label does not match unrelated nodes`() = runTest {
        check("  ", settingsPage("Other App")) shouldBe false
    }

    @Test
    fun `comparison is case-sensitive`() = runTest {
        check("reminder flex", settingsPage("Reminder FLEX")) shouldBe false
    }

    @Test
    fun `node text with a line break matches a label with a space`() = runTest {
        check("Reminder FLEX", settingsPage("Reminder\nFLEX")) shouldBe true
    }

    @Test
    fun `normalized label is found inside normalized node text`() = runTest {
        check("Reminder\nFLEX", settingsPage("App: Reminder\tFLEX (installed)")) shouldBe true
    }

    @Test
    fun `empty label does not match unrelated nodes`() = runTest {
        check("", settingsPage("Other App")) shouldBe false
    }

    @Test
    fun `nodes without text do not match`() = runTest {
        check("Reminder FLEX", node(null, node(null), node(null, node(null)))) shouldBe false
    }

    @Test
    fun `truncated header title matches the label`() = runTest {
        check(
            "Samsung on-device Resource Deutsch (Deutschland)",
            headerPage("Samsung on-device Resource Deutsch (Deutschlan…"),
        ) shouldBe true
    }

    @Test
    fun `truncated header title with three dots matches the label`() = runTest {
        check(
            "Samsung on-device Resource Deutsch (Deutschland)",
            headerPage("Samsung on-device Resource Deutsch (Deutschlan..."),
        ) shouldBe true
    }

    @Test
    fun `truncated header title of another app does not match`() = runTest {
        check(
            "Samsung on-device Resource Deutsch (Deutschland)",
            headerPage("Samsung on-device Resource English (United Kin…"),
        ) shouldBe false
    }

    @Test
    fun `truncated header title below the minimum prefix does not match`() = runTest {
        check("Samsung on-device Resource", headerPage("Samsung…")) shouldBe false
    }

    @Test
    fun `truncated header title with nine prefix characters does not match`() = runTest {
        check("Samsung on-device Resource", headerPage("Samsung on…")) shouldBe false
    }

    @Test
    fun `truncated header title with ten prefix characters matches`() = runTest {
        check("Samsung on-device Resource", headerPage("Samsung on-…")) shouldBe true
    }

    @Test
    fun `truncated title on a node without the header id does not match`() = runTest {
        check(
            "Samsung on-device Resource Deutsch (Deutschland)",
            settingsPage("Samsung on-device Resource Deutsch (Deutschlan…"),
        ) shouldBe false
    }

    @Test
    fun `shortened header title without an ellipsis does not match`() = runTest {
        check(
            "Samsung on-device Resource Deutsch (Deutschland)",
            headerPage("Samsung on-device Resource Deutsch (Deutschlan"),
        ) shouldBe false
    }

    @Test
    fun `truncated header title matches a label with a line break`() = runTest {
        check(
            "Samsung on-device\nResource Deutsch (Deutschland)",
            headerPage("Samsung on-device Resource Deutsch (Deutschlan…"),
        ) shouldBe true
    }

    @Test
    fun `truncated header title with a line break matches a label with a space`() = runTest {
        check(
            "Samsung on-device Resource Deutsch (Deutschland)",
            headerPage("Samsung on-device\nResource Deutsch (Deutschlan…"),
        ) shouldBe true
    }

    @Test
    fun `truncated package name in the header does not match`() = runTest {
        check("Target App", headerPage("com.example.tar…")) shouldBe false
    }

    @Test
    fun `truncated header does not match a label that falls back to the package name`() = runTest {
        check("com.example.target", headerPage("com.example.tar…")) shouldBe false
    }

    @Test
    fun `held label of a package not found by name matches`() = runTest {
        check(null, settingsPage("Android System WebView"), appInfo("Android System WebView")) shouldBe true
    }

    @Test
    fun `held label of a package not found by name does not match a different app`() = runTest {
        check(null, settingsPage("Other App"), appInfo("Android System WebView")) shouldBe false
    }

    @Test
    fun `held label resource of a package not found by name matches`() = runTest {
        val held = appInfo(labelRes = R.string.automation_active_title)
        val pm = packageManager()

        check(null, settingsPage(resLabel), held, funnelOver(pm)) shouldBe true
        verify { pm.getResourcesForApplication(held) }
    }

    @Test
    fun `failing to open resources keeps the held label`() = runTest {
        val held = appInfo("Android System WebView", labelRes = R.string.automation_active_title)
        val pm = packageManager(resources = { throw RuntimeException("Broken resources") })

        check(null, settingsPage("Android System WebView"), held, funnelOver(pm)) shouldBe true
    }

    @Test
    fun `missing label resource keeps the held label`() = runTest {
        val held = appInfo("Android System WebView", labelRes = 0x7f0fffff)

        check(null, settingsPage("Android System WebView"), held, funnelOver(packageManager())) shouldBe true
    }

    @Test
    fun `package not found by name without held info only matches its package name`() = runTest {
        check(null, settingsPage("Android System WebView")) shouldBe false
        check(null, settingsPage(targetPkg.name)) shouldBe true
    }

    @Test
    fun `label resource of a package found by name matches`() = runTest {
        val pm = packageManager(byName = appInfo(labelRes = R.string.automation_active_title))

        check(null, settingsPage(resLabel), funnel = funnelOver(pm)) shouldBe true
    }
}
