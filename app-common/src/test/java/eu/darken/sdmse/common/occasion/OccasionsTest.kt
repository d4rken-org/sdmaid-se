package eu.darken.sdmse.common.occasion

import eu.darken.sdmse.common.occasion.Occasions.Period
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import java.time.LocalDate

class OccasionsTest : BaseTest() {

    private fun on(year: Int, month: Int, day: Int) = Occasions.current(LocalDate.of(year, month, day))

    @Test
    fun `halloween runs from october 24th to 31st`() {
        on(2026, 10, 23) shouldBe Period.NONE
        on(2026, 10, 24) shouldBe Period.HALLOWEEN
        on(2026, 10, 31) shouldBe Period.HALLOWEEN
        on(2026, 11, 1) shouldBe Period.NONE
    }

    @Test
    fun `st patricks is march 17th`() {
        on(2026, 3, 16) shouldBe Period.NONE
        on(2026, 3, 17) shouldBe Period.ST_PATRICKS
        on(2026, 3, 18) shouldBe Period.NONE
    }

    @Test
    fun `april fools is april 1st`() {
        on(2026, 3, 31) shouldBe Period.NONE
        on(2026, 4, 1) shouldBe Period.APRIL_FOOLS
        on(2026, 4, 2) shouldBe Period.NONE
    }

    @Test
    fun `oktoberfest when september 1st is a sunday`() {
        on(2024, 9, 20) shouldBe Period.NONE
        on(2024, 9, 21) shouldBe Period.OKTOBERFEST
        on(2024, 9, 23) shouldBe Period.OKTOBERFEST
        on(2024, 9, 24) shouldBe Period.NONE
    }

    @Test
    fun `oktoberfest when september 1st is a monday`() {
        on(2025, 9, 19) shouldBe Period.NONE
        on(2025, 9, 20) shouldBe Period.OKTOBERFEST
        on(2025, 9, 22) shouldBe Period.OKTOBERFEST
        on(2025, 9, 23) shouldBe Period.NONE
    }

    @Test
    fun `oktoberfest when september 1st is a tuesday`() {
        on(2026, 9, 18) shouldBe Period.NONE
        on(2026, 9, 19) shouldBe Period.OKTOBERFEST
        on(2026, 9, 21) shouldBe Period.OKTOBERFEST
        on(2026, 9, 22) shouldBe Period.NONE
    }

    @Test
    fun `oktoberfest when september 1st is a friday in a leap year`() {
        on(2028, 9, 15) shouldBe Period.NONE
        on(2028, 9, 16) shouldBe Period.OKTOBERFEST
        on(2028, 9, 18) shouldBe Period.OKTOBERFEST
        on(2028, 9, 19) shouldBe Period.NONE
    }

    @Test
    fun `oktoberfest when september 1st is a saturday`() {
        on(2029, 9, 15) shouldBe Period.NONE
        on(2029, 9, 21) shouldBe Period.NONE
        on(2029, 9, 22) shouldBe Period.OKTOBERFEST
        on(2029, 9, 24) shouldBe Period.OKTOBERFEST
        on(2029, 9, 25) shouldBe Period.NONE
    }

    @Test
    fun `christmas runs from december 21st to 27th`() {
        on(2026, 12, 20) shouldBe Period.NONE
        on(2026, 12, 21) shouldBe Period.XMAS
        on(2026, 12, 27) shouldBe Period.XMAS
    }

    @Test
    fun `new year runs from december 28th to january 1st`() {
        on(2026, 12, 28) shouldBe Period.NEW_YEAR
        on(2026, 12, 31) shouldBe Period.NEW_YEAR
        on(2027, 1, 1) shouldBe Period.NEW_YEAR
        on(2027, 1, 2) shouldBe Period.NONE
    }

    @Test
    fun `leap day is no occasion`() {
        on(2028, 2, 29) shouldBe Period.NONE
    }

    // The occasion-override debug file holds these names.
    @Test
    fun `period names are stable`() {
        Period.entries.map { it.name }.toSet() shouldBe setOf(
            "HALLOWEEN",
            "ST_PATRICKS",
            "APRIL_FOOLS",
            "OKTOBERFEST",
            "XMAS",
            "NEW_YEAR",
            "NONE",
        )
    }

    @Test
    fun `override file content is trimmed and case-insensitive`() {
        Occasions.parseOverride(" halloween\n") shouldBe Period.HALLOWEEN
        Occasions.parseOverride("St_Patricks") shouldBe Period.ST_PATRICKS
        Occasions.parseOverride("NONE") shouldBe Period.NONE
    }

    @Test
    fun `missing, blank or unknown override content follows the calendar`() {
        Occasions.parseOverride(null) shouldBe null
        Occasions.parseOverride("") shouldBe null
        Occasions.parseOverride(" \n") shouldBe null
        Occasions.parseOverride("EASTER") shouldBe null
    }

    @Test
    fun `a pin beats the override, which beats the calendar`() {
        val halloween = LocalDate.of(2026, 10, 30)
        Occasions.resolve(pinned = Period.XMAS, override = Period.NEW_YEAR, today = halloween) shouldBe Period.XMAS
        Occasions.resolve(pinned = null, override = Period.NEW_YEAR, today = halloween) shouldBe Period.NEW_YEAR
        Occasions.resolve(pinned = null, override = null, today = halloween) shouldBe Period.HALLOWEEN
    }

    @Test
    fun `a NONE override or pin hides the calendar occasion`() {
        val halloween = LocalDate.of(2026, 10, 30)
        Occasions.resolve(pinned = null, override = Period.NONE, today = halloween) shouldBe Period.NONE
        Occasions.resolve(pinned = Period.NONE, override = Period.XMAS, today = halloween) shouldBe Period.NONE
    }
}
