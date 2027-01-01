package eu.darken.sdmse.appcontrol.core.automation

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import eu.darken.sdmse.common.ca.toCaString
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import testhelpers.BaseTest
import testhelpers.TestApplication

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class AppControlAutomationSubtitleTest : BaseTest() {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    @Config(qualifiers = "zh-rHK")
    fun `Hong Kong force stop subtitle has no stray placeholder`() {
        eu.darken.sdmse.appcontrol.R.string.appcontrol_automation_subtitle_force_stopping
            .toCaString()
            .get(context) shouldBe "正在強制停止…"
    }
}
