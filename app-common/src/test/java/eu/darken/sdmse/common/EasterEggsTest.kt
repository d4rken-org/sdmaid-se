package eu.darken.sdmse.common

import eu.darken.sdmse.common.occasion.Occasions.Period
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import kotlin.random.Random

class EasterEggsTest : BaseTest() {

    private val everySeasonal = Period.entries.flatMap { seasonalEggs(it) }.toSet()

    @Test
    fun `every occasion has its own loading lines`() {
        Period.entries.filter { it != Period.NONE }.forEach { seasonalEggs(it).shouldNotBeEmpty() }
        seasonalEggs(Period.NONE).shouldBeEmpty()
    }

    @Test
    fun `seasonal and general lines don't overlap`() {
        everySeasonal.intersect(generalEggs.toSet()).shouldBeEmpty()
    }

    @Test
    fun `outside an occasion only general lines are drawn`() {
        val random = Random(42)
        repeat(200) {
            (easterEggProgressMsg(Period.NONE, random) in generalEggs) shouldBe true
        }
    }

    @Test
    fun `during an occasion its own and general lines are both drawn`() {
        Period.entries.filter { it != Period.NONE }.forEach { occasion ->
            val random = Random(42)
            val drawn = List(200) { easterEggProgressMsg(occasion, random) }
            val (seasonal, general) = drawn.partition { it in everySeasonal }

            seasonal.all { it in seasonalEggs(occasion) } shouldBe true
            seasonal.shouldNotBeEmpty()
            general.all { it in generalEggs } shouldBe true
            general.shouldNotBeEmpty()
        }
    }
}
