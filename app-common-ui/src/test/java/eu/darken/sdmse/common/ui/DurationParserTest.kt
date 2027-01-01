package eu.darken.sdmse.common.ui

import androidx.test.core.app.ApplicationProvider
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import testhelpers.BaseTest
import testhelpers.TestApplication
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApplication::class)
class DurationParserTest : BaseTest() {

    private val parser by lazy { DurationParser(ApplicationProvider.getApplicationContext()) }

    @Test
    @Config(qualifiers = "en")
    fun `english accepts singular and plural units for any number`() {
        parser.parse("1 hour") shouldBe Duration.ofHours(1)
        parser.parse("1 hours") shouldBe Duration.ofHours(1)
        parser.parse("2 hour") shouldBe Duration.ofHours(2)
        parser.parse("48 hours") shouldBe Duration.ofHours(48)
        parser.parse("1.4 hours") shouldBe Duration.ofHours(1)
        parser.parse("1 day") shouldBe Duration.ofDays(1)
        parser.parse("1 days") shouldBe Duration.ofDays(1)
        parser.parse("3 days") shouldBe Duration.ofDays(3)
    }

    @Test
    @Config(qualifiers = "en")
    fun `english accepts abbreviated units`() {
        parser.parse("2 h") shouldBe Duration.ofHours(2)
        parser.parse("5 d") shouldBe Duration.ofDays(5)
    }

    @Test
    @Config(qualifiers = "en")
    fun `english rejects unknown input`() {
        parser.parse("abc").shouldBeNull()
        parser.parse("5 weeks").shouldBeNull()
    }

    @Test
    @Config(qualifiers = "lt")
    fun `lithuanian accepts every plural form for any number`() {
        parser.parse("1 valandos") shouldBe Duration.ofHours(1)
        parser.parse("2 valanda") shouldBe Duration.ofHours(2)
        parser.parse("1 valandų") shouldBe Duration.ofHours(1)
        parser.parse("2 valandos") shouldBe Duration.ofHours(2)
        parser.parse("1 dienos") shouldBe Duration.ofDays(1)
        parser.parse("5 diena") shouldBe Duration.ofDays(5)
        parser.parse("21 dienų") shouldBe Duration.ofDays(21)
        parser.parse("10 dienų") shouldBe Duration.ofDays(10)
    }

    @Test
    @Config(qualifiers = "is")
    fun `icelandic keeps the number-specific match before other forms`() {
        parser.parse("1 r") shouldBe Duration.ofDays(1)
        parser.parse("1 klukkustundir") shouldBe Duration.ofHours(1)
        parser.parse("2 dagur") shouldBe Duration.ofDays(2)
    }
}
