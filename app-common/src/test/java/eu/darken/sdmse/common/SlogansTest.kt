package eu.darken.sdmse.common

import eu.darken.sdmse.common.occasion.Occasions.Period
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import kotlin.random.Random

class SlogansTest : BaseTest() {

    @Test
    fun `every occasion has its own slogans`() {
        Period.entries.filter { it != Period.NONE }.forEach { seasonalSlogans(it).shouldNotBeEmpty() }
        seasonalSlogans(Period.NONE).shouldBeEmpty()
    }

    @Test
    fun `outside an occasion only general slogans are drawn`() {
        val random = Random(42)
        val drawn = List(200) { pickSlogan(Period.NONE, random) }
        drawn.all { it in generalSlogans } shouldBe true
        drawn.toSet() shouldBe generalSlogans.toSet()
    }

    @Test
    fun `during an occasion only its own slogans are drawn`() {
        Period.entries.filter { it != Period.NONE }.forEach { occasion ->
            val random = Random(42)
            val drawn = List(100) { pickSlogan(occasion, random) }
            drawn.toSet() shouldBe seasonalSlogans(occasion).toSet()
        }
    }

    // The Rickroll long-press hangs off this slogan; it belongs to the year-round pool only.
    @Test
    fun `the rickroll slogan never shows during an occasion`() {
        Period.entries.filter { it != Period.NONE }.forEach {
            seasonalSlogans(it) shouldNotContain R.string.slogan_message_8
        }
    }
}
