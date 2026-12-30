package eu.darken.sdmse.common.occasion

import eu.darken.sdmse.common.occasion.Occasions.Period
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import testhelpers.coroutine.runTest2
import java.time.LocalDate

class OccasionSourceTest : BaseTest() {

    private val plainDay = LocalDate.of(2026, 6, 10)
    private val halloween = LocalDate.of(2026, 10, 30)

    private suspend fun refresh(content: String?, today: LocalDate = plainDay) =
        OccasionSource.refresh(readOverride = { content }, today = { today })

    @AfterEach
    fun reset() = runTest2 { refresh(null) }

    @Test
    fun `without an override the calendar decides`() = runTest2 {
        refresh(null, today = halloween)
        OccasionSource.state.value shouldBe Period.HALLOWEEN
    }

    @Test
    fun `an override wins and can be replaced`() = runTest2 {
        refresh("xmas")
        OccasionSource.state.value shouldBe Period.XMAS
        refresh("OKTOBERFEST")
        OccasionSource.state.value shouldBe Period.OKTOBERFEST
    }

    @Test
    fun `a NONE override hides the calendar occasion`() = runTest2 {
        refresh("NONE", today = halloween)
        OccasionSource.state.value shouldBe Period.NONE
    }

    @Test
    fun `a removed, emptied or invalid override clears it`() = runTest2 {
        listOf(null, "", "EASTER").forEach { content ->
            refresh("XMAS")
            refresh(content, today = halloween)
            OccasionSource.state.value shouldBe Period.HALLOWEEN
        }
    }

    @Test
    fun `the date is re-read on every refresh`() = runTest2 {
        refresh(null, today = plainDay)
        OccasionSource.state.value shouldBe Period.NONE
        refresh(null, today = halloween)
        OccasionSource.state.value shouldBe Period.HALLOWEEN
    }
}
