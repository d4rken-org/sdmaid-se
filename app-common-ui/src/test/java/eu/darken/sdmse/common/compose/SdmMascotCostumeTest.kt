package eu.darken.sdmse.common.compose

import eu.darken.sdmse.common.occasion.Occasions.Period
import eu.darken.sdmse.common.ui.R
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeUnique
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class SdmMascotCostumeTest : BaseTest() {

    private val occasions = Period.entries.filter { it != Period.NONE }

    @Test
    fun `every occasion has its own hat and cup`() {
        val costumes = occasions.map { occasion ->
            withClue(occasion) {
                resolveCostume(SdmMascotMode.Animated, occasion).shouldNotBeNull().also { it.cup.shouldNotBeNull() }
            }
        }
        costumes.map { it.hat.drawableRes }.shouldBeUnique()
        costumes.map { it.cup }.shouldBeUnique()
    }

    @Test
    fun `each occasion wears its own costume`() {
        val expected = mapOf(
            Period.HALLOWEEN to (R.drawable.mascot_hat_witch to CupCostume.HALLOWEEN),
            Period.ST_PATRICKS to (R.drawable.mascot_hat_stpatricks to CupCostume.ST_PATRICKS),
            Period.APRIL_FOOLS to (R.drawable.mascot_hat_aprilfools to CupCostume.APRIL_FOOLS),
            Period.OKTOBERFEST to (R.drawable.mascot_hat_oktoberfest to CupCostume.OKTOBERFEST),
            Period.XMAS to (R.drawable.mascot_hat_xmas to CupCostume.CHRISTMAS),
            Period.NEW_YEAR to (R.drawable.mascot_hat_newyears to CupCostume.NEW_YEAR),
        )
        expected.forEach { (occasion, costume) ->
            withClue(occasion) {
                val actual = resolveCostume(SdmMascotMode.Animated, occasion).shouldNotBeNull()
                actual.hat.drawableRes shouldBe costume.first
                actual.cup shouldBe costume.second
            }
        }
    }

    @Test
    fun `no occasion means no costume`() {
        resolveCostume(SdmMascotMode.Animated, Period.NONE).shouldBeNull()
    }

    @Test
    fun `party wears the new year hat with the plain cup on any day`() {
        val newYearHat = resolveCostume(SdmMascotMode.Animated, Period.NEW_YEAR)!!.hat
        Period.entries.forEach { occasion ->
            withClue(occasion) {
                val party = resolveCostume(SdmMascotMode.Party, occasion).shouldNotBeNull()
                party.hat shouldBe newYearHat
                party.cup.shouldBeNull()
            }
        }
    }
}
