package eu.darken.sdmse.automation.core

import android.content.Context
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import eu.darken.sdmse.automation.core.ForceStopGuard.Companion.KEY_BUTTON_TARGETS
import eu.darken.sdmse.automation.core.ForceStopGuard.Companion.KEY_SHORTCUT_TARGET
import eu.darken.sdmse.common.SystemSettingsProvider
import eu.darken.sdmse.common.pkgs.Pkg
import eu.darken.sdmse.common.pkgs.toPkgId
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import testhelpers.BaseTest
import testhelpers.TestApplication

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class ForceStopGuardTest : BaseTest() {

    private val values = mutableMapOf<String, String?>()
    private val failing = mutableSetOf<String>()

    private suspend fun resolve(): Set<Pkg.Id>? = ForceStopGuard.resolveProtectedPkgs { key ->
        if (key in failing) throw SecurityException("No access to $key")
        values[key]
    }

    @Test fun `nothing configured protects nothing`() = runTest {
        resolve() shouldBe emptySet()
    }

    @Test fun `enabled accessibility services are protected`() = runTest {
        values[Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES] =
            "com.example.reader/com.example.reader.ReaderService:com.example.tool/.ToolService"
        resolve() shouldBe setOf("com.example.reader".toPkgId(), "com.example.tool".toPkgId())
    }

    @Test fun `accessibility shortcut target is protected`() = runTest {
        values[KEY_SHORTCUT_TARGET] = "com.example.shortcut/.ShortcutService"
        resolve() shouldBe setOf("com.example.shortcut".toPkgId())
    }

    @Test fun `accessibility button targets are protected`() = runTest {
        values[KEY_BUTTON_TARGETS] = "com.example.button/.ButtonService:com.example.other/.OtherService"
        resolve() shouldBe setOf("com.example.button".toPkgId(), "com.example.other".toPkgId())
    }

    @Test fun `default keyboard is protected`() = runTest {
        values[Settings.Secure.DEFAULT_INPUT_METHOD] = "com.example.keyboard/com.example.keyboard.KeyboardService"
        resolve() shouldBe setOf("com.example.keyboard".toPkgId())
    }

    @Test fun `default keyboard with a relative class name is protected`() = runTest {
        values[Settings.Secure.DEFAULT_INPUT_METHOD] = "com.example.keyboard/.KeyboardService"
        resolve() shouldBe setOf("com.example.keyboard".toPkgId())
    }

    @Test fun `all sources are combined`() = runTest {
        values[Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES] = "com.example.reader/.ReaderService"
        values[KEY_SHORTCUT_TARGET] = "com.example.shortcut/.ShortcutService"
        values[KEY_BUTTON_TARGETS] = "com.example.button/.ButtonService"
        values[Settings.Secure.DEFAULT_INPUT_METHOD] = "com.example.keyboard/.KeyboardService"
        resolve() shouldBe setOf(
            "com.example.reader".toPkgId(),
            "com.example.shortcut".toPkgId(),
            "com.example.button".toPkgId(),
            "com.example.keyboard".toPkgId(),
        )
    }

    @Test fun `blank and garbage values protect nothing`() = runTest {
        values[Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES] = "::"
        values[KEY_SHORTCUT_TARGET] = ""
        values[KEY_BUTTON_TARGETS] = "garbage"
        values[Settings.Secure.DEFAULT_INPUT_METHOD] = "   "
        resolve() shouldBe emptySet()
    }

    @Test fun `garbage keyboard id protects nothing`() = runTest {
        values[Settings.Secure.DEFAULT_INPUT_METHOD] = "notacomponent"
        resolve() shouldBe emptySet()
    }

    @Test fun `failing enabled services read is unknown`() = runTest {
        values[Settings.Secure.DEFAULT_INPUT_METHOD] = "com.example.keyboard/.KeyboardService"
        failing.add(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        resolve() shouldBe null
    }

    @Test fun `failing default keyboard read is unknown`() = runTest {
        values[Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES] = "com.example.reader/.ReaderService"
        failing.add(Settings.Secure.DEFAULT_INPUT_METHOD)
        resolve() shouldBe null
    }

    @Test fun `failing shortcut reads are ignored`() = runTest {
        values[Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES] = "com.example.reader/.ReaderService"
        values[Settings.Secure.DEFAULT_INPUT_METHOD] = "com.example.keyboard/.KeyboardService"
        failing.add(KEY_SHORTCUT_TARGET)
        failing.add(KEY_BUTTON_TARGETS)
        resolve() shouldBe setOf("com.example.reader".toPkgId(), "com.example.keyboard".toPkgId())
    }

    @Test fun `one failing shortcut read keeps the other`() = runTest {
        values[KEY_BUTTON_TARGETS] = "com.example.button/.ButtonService"
        failing.add(KEY_SHORTCUT_TARGET)
        resolve() shouldBe setOf("com.example.button".toPkgId())
    }

    @Test fun `guard reads the secure settings`() = runTest {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "com.example.reader/.Svc")
        Settings.Secure.putString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD, "com.example.keyboard/.Ime")
        Settings.Secure.putString(resolver, KEY_SHORTCUT_TARGET, "com.example.shortcut/.Svc")
        Settings.Secure.putString(resolver, KEY_BUTTON_TARGETS, "com.example.button/.Svc")
        val settingsProvider = mockk<SystemSettingsProvider> {
            every { contentResolver } returns resolver
        }

        ForceStopGuard(settingsProvider).protectedPkgs() shouldBe setOf(
            "com.example.reader".toPkgId(),
            "com.example.keyboard".toPkgId(),
            "com.example.shortcut".toPkgId(),
            "com.example.button".toPkgId(),
        )
    }

    @Test fun `guard is unknown when the secure settings can't be read`() = runTest {
        val settingsProvider = mockk<SystemSettingsProvider> {
            every { contentResolver } throws SecurityException("No access")
        }

        ForceStopGuard(settingsProvider).protectedPkgs() shouldBe null
    }
}
