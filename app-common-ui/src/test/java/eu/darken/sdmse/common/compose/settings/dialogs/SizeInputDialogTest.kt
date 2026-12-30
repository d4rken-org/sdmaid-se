package eu.darken.sdmse.common.compose.settings.dialogs

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import eu.darken.sdmse.common.R
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import io.kotest.matchers.shouldBe
import org.junit.Test
import testhelpers.compose.BaseComposeRobolectricTest

class SizeInputDialogTest : BaseComposeRobolectricTest() {

    private val saved = mutableListOf<Long>()

    private fun setDialog(
        currentSize: Long,
        minimumSize: Long? = null,
        maximumSize: Long? = null,
    ) {
        composeRule.setContent {
            PreviewWrapper {
                if (minimumSize != null && maximumSize != null) {
                    SizeInputDialog(
                        titleRes = R.string.general_save_action,
                        currentSize = currentSize,
                        onSave = { saved.add(it) },
                        onReset = {},
                        onDismiss = {},
                        minimumSize = minimumSize,
                        maximumSize = maximumSize,
                    )
                } else {
                    SizeInputDialog(
                        titleRes = R.string.general_save_action,
                        currentSize = currentSize,
                        onSave = { saved.add(it) },
                        onReset = {},
                        onDismiss = {},
                    )
                }
            }
        }
    }

    private fun field() = composeRule.onNode(hasSetTextAction())

    private fun save() = composeRule.onNode(hasText("Save") and hasClickAction())

    private fun slider() = composeRule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))

    private fun setSlider(value: Float) {
        slider().performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
    }

    private fun type(text: String) {
        field().performTextReplacement(text)
    }

    private fun saveAndGet(): Long {
        save().assertIsEnabled()
        save().performClick()
        composeRule.waitForIdle()
        return saved.single()
    }

    @Test
    fun `typed 1000 B saves 1000 bytes`() {
        setDialog(currentSize = 16 * 1024L)
        type("1000 B")
        saveAndGet() shouldBe 1000L
    }

    @Test
    fun `typed 10 MB saves 10 million bytes`() {
        setDialog(currentSize = 16 * 1024L)
        type("10 MB")
        saveAndGet() shouldBe 10_000_000L
    }

    @Test
    fun `untouched dialog saves the current size unchanged`() {
        setDialog(currentSize = 12_345L)
        saveAndGet() shouldBe 12_345L
    }

    @Test
    fun `untouched dialog saves a KiB multiple unchanged`() {
        setDialog(currentSize = 48 * 1024L)
        saveAndGet() shouldBe 49_152L
    }

    @Test
    fun `typed size just below the upper bound is saved exactly`() {
        setDialog(currentSize = GIB, minimumSize = ANALYZER_MIN, maximumSize = ANALYZER_MAX)
        type("34359738367 B")
        saveAndGet() shouldBe 34_359_738_367L
    }

    @Test
    fun `interior slider position saves a whole kB within range`() {
        setDialog(currentSize = 16 * 1024L)
        setSlider(50_000.5f)
        val result = saveAndGet()
        result shouldBe 50_000_000L
        (result % 1000L) shouldBe 0L
    }

    @Test
    fun `interior slider position on a wide range saves a whole kB within range`() {
        setDialog(currentSize = GIB, minimumSize = ANALYZER_MIN, maximumSize = ANALYZER_MAX)
        setSlider(5_000_000f)
        val result = saveAndGet()
        (result % 1000L) shouldBe 0L
        (result in ANALYZER_MIN..ANALYZER_MAX) shouldBe true
    }

    @Test
    fun `slider at the start saves the exact minimum`() {
        setDialog(currentSize = GIB, minimumSize = ANALYZER_MIN, maximumSize = ANALYZER_MAX)
        setSlider(ANALYZER_MIN.toFloat() / 1000L)
        saveAndGet() shouldBe 104_857_600L
    }

    @Test
    fun `slider at the end saves the exact maximum`() {
        setDialog(currentSize = GIB, minimumSize = ANALYZER_MIN, maximumSize = ANALYZER_MAX)
        setSlider(ANALYZER_MAX.toFloat() / 1000L)
        saveAndGet() shouldBe 34_359_738_368L
    }

    @Test
    fun `slider at the start saves a minimum that is not a whole kB`() {
        setDialog(currentSize = 1_000_000L, minimumSize = 1_500L, maximumSize = 2_500_500L)
        setSlider(1_500L.toFloat() / 1000L)
        saveAndGet() shouldBe 1_500L
    }

    @Test
    fun `slider at the end saves a maximum that is not a whole kB`() {
        setDialog(currentSize = 1_000_000L, minimumSize = 1_500L, maximumSize = 2_500_500L)
        setSlider(2_500_500L.toFloat() / 1000L)
        saveAndGet() shouldBe 2_500_500L
    }

    @Test
    fun `slider move after invalid text clears the error and enables save`() {
        setDialog(currentSize = 16 * 1024L)
        type("abc")
        composeRule.onNodeWithText("Invalid input").assertExists()
        save().assertIsNotEnabled()

        setSlider(2_000f)

        composeRule.onNodeWithText("Invalid input").assertDoesNotExist()
        saveAndGet() shouldBe 2_000_000L
    }

    @Test
    fun `typed size below the minimum disables save`() {
        setDialog(currentSize = GIB, minimumSize = ANALYZER_MIN, maximumSize = ANALYZER_MAX)
        type("1 MB")
        save().assertIsNotEnabled()
        save().performClick()
        composeRule.waitForIdle()
        saved shouldBe emptyList()
    }

    @Test
    fun `typed size above the maximum disables save`() {
        setDialog(currentSize = GIB, minimumSize = ANALYZER_MIN, maximumSize = ANALYZER_MAX)
        type("34359738369 B")
        save().assertIsNotEnabled()
        save().performClick()
        composeRule.waitForIdle()
        saved shouldBe emptyList()
    }

    companion object {
        private const val GIB = 1024L * 1024L * 1024L
        private const val ANALYZER_MIN = 100L * 1024L * 1024L
        private const val ANALYZER_MAX = 32L * 1024L * 1024L * 1024L
    }
}
