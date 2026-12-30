package eu.darken.sdmse.common.occasion

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.kotest.matchers.shouldBe
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import testhelpers.BaseTest
import testhelpers.TestApplication

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class OccasionOverrideFileTest : BaseTest() {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file get() = context.getExternalFilesDir(null)!!.resolve("occasion-override")

    @After
    fun cleanup() {
        file.deleteRecursively()
    }

    @Test
    fun `no file means no override`() {
        readOccasionOverride(context) shouldBe null
    }

    @Test
    fun `the file content is handed to the parser as is`() {
        file.writeText(" halloween\n")
        readOccasionOverride(context) shouldBe " halloween\n"
    }

    @Test
    fun `a directory in its place is no override`() {
        file.mkdirs()
        readOccasionOverride(context) shouldBe null
    }
}
