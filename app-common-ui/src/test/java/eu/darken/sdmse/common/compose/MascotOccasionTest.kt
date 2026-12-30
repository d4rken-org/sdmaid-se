package eu.darken.sdmse.common.compose

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import eu.darken.sdmse.common.LoadingEggText
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import eu.darken.sdmse.common.occasion.OccasionSource
import eu.darken.sdmse.common.occasion.Occasions.Period
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import testhelpers.compose.BaseComposeRobolectricTest
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import eu.darken.sdmse.common.R as CommonR

class MascotOccasionTest : BaseComposeRobolectricTest() {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val halloween = LocalDate.of(2026, 10, 30)

    private val halloweenLines by lazy {
        listOf(
            CommonR.string.general_progress_loading_egg_halloween_0,
            CommonR.string.general_progress_loading_egg_halloween_1,
            CommonR.string.general_progress_loading_egg_halloween_2,
            CommonR.string.general_progress_loading_egg_halloween_3,
        ).map { context.getString(it) }.toSet()
    }

    private fun setLive(content: String?, today: LocalDate = halloween) = runBlocking {
        OccasionSource.refresh(readOverride = { content }, today = { today })
    }

    @After
    fun reset() = setLive(null, today = LocalDate.of(2026, 6, 10))

    @Test
    fun `without a pin the live occasion is used`() {
        setLive(null)
        var seen: Period? = null
        composeRule.setContent { seen = currentOccasion() }
        composeRule.runOnIdle { seen shouldBe Period.HALLOWEEN }
    }

    @Test
    fun `a live change reaches the composition`() {
        setLive(null)
        var seen: Period? = null
        composeRule.setContent { seen = currentOccasion() }
        setLive("XMAS")
        composeRule.runOnIdle { seen shouldBe Period.XMAS }
    }

    @Test
    fun `PreviewWrapper pins NONE against a live occasion`() {
        setLive(null)
        var seen: Period? = null
        composeRule.setContent { PreviewWrapper { seen = currentOccasion() } }
        composeRule.runOnIdle { seen shouldBe Period.NONE }
    }

    @Test
    fun `a pin inside PreviewWrapper beats the wrapper's`() {
        var seen: Period? = null
        composeRule.setContent {
            PreviewWrapper {
                CompositionLocalProvider(LocalMascotOccasion provides Period.OKTOBERFEST) { seen = currentOccasion() }
            }
        }
        composeRule.runOnIdle { seen shouldBe Period.OKTOBERFEST }
    }

    @Test
    fun `the progress loading line follows the live occasion`() {
        setLive(null)
        composeRule.setContent { LoadingLines() }
        // Half the draws are seasonal, so 20 lines without one would mean the occasion never reached them.
        readLines().filter { it in halloweenLines }.shouldNotBeEmpty()
    }

    @Test
    fun `the progress loading line follows the PreviewWrapper pin`() {
        setLive(null)
        composeRule.setContent { PreviewWrapper { LoadingLines() } }
        readLines().none { it in halloweenLines } shouldBe true
    }

    @Test
    fun `a loading line stays across unrelated recompositions`() {
        var tick by mutableIntStateOf(0)
        val compositions = AtomicInteger()
        composeRule.setContent { LoadingLines(recompose = { tick }, onComposed = { compositions.incrementAndGet() }) }
        composeRule.waitForIdle()
        val before = readLines()
        val composedBefore = compositions.get()

        composeRule.runOnIdle { tick++ }
        composeRule.waitForIdle()

        (compositions.get() > composedBefore) shouldBe true
        readLines() shouldBe before
    }

    @Composable
    private fun LoadingLines(recompose: () -> Int = { 0 }, onComposed: () -> Unit = {}) {
        Column {
            recompose()
            SideEffect { onComposed() }
            repeat(LINES) { Text(text = LoadingEggText.asProgressText(), modifier = Modifier.testTag("egg$it")) }
        }
    }

    private fun readLines(): List<String> = List(LINES) {
        composeRule.onNodeWithTag("egg$it").fetchSemanticsNode().config[SemanticsProperties.Text].single().text
    }

    companion object {
        private const val LINES = 20
    }
}
