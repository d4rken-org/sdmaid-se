package eu.darken.sdmse.common.compose.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.Test
import testhelpers.compose.BaseComposeRobolectricTest

class UpgradeBadgeTest : BaseComposeRobolectricTest() {

    @Composable
    private fun ScaledBadge(tag: String, fontScale: Float) {
        CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = fontScale)) {
            // Stands in for the settings row, which merges its descendants into one a11y node.
            Box(Modifier.testTag("$tag-host").semantics(mergeDescendants = true) {}) {
                UpgradeBadge(modifier = Modifier.testTag(tag), label = LABEL)
            }
        }
    }

    @Test
    fun `below the threshold the chip draws the label in onPrimaryContainer`() {
        var onPrimaryContainer = Color.Unspecified
        composeRule.setContent {
            PreviewWrapper {
                onPrimaryContainer = MaterialTheme.colorScheme.onPrimaryContainer
                ScaledBadge(TAG_CHIP, fontScale = 1.49f)
            }
        }

        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNode(hasText(LABEL) and hasAnyAncestor(hasTestTag(TAG_CHIP)), useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        results.first().layoutInput.style.color shouldBe onPrimaryContainer
    }

    @Test
    fun `from the threshold only the star remains, sized with the text`() {
        composeRule.setContent {
            PreviewWrapper { ScaledBadge(TAG_STAR, fontScale = ICON_ONLY_FONT_SCALE) }
        }

        // Font scaling is non-linear, so 18sp at 1.5x is not simply 27dp.
        val expected = with(Density(1f, fontScale = ICON_ONLY_FONT_SCALE)) { 18.sp.toDp() }
        (expected > 18.dp) shouldBe true
        composeRule.onNodeWithTag(TAG_STAR, useUnmergedTree = true)
            .assertWidthIsEqualTo(expected)
            .assertHeightIsEqualTo(expected)
        composeRule.onNodeWithTag(TAG_STAR, useUnmergedTree = true).fetchSemanticsNode()
            .config.contains(SemanticsActions.GetTextLayoutResult) shouldBe false
    }

    @Test
    fun `TalkBack reads requires upgrade and the label in both forms`() {
        composeRule.setContent {
            PreviewWrapper {
                Column {
                    ScaledBadge(TAG_CHIP, fontScale = 1f)
                    ScaledBadge(TAG_STAR, fontScale = 2f)
                }
            }
        }

        listOf(TAG_CHIP, TAG_STAR).forEach { tag ->
            composeRule.onNodeWithTag("$tag-host").fetchSemanticsNode()
                .config[SemanticsProperties.Text].map { it.text } shouldBe listOf("Requires upgrade", LABEL)
        }
    }

    @Test
    fun `each accessibility node holds one text, Android only reads the first entry of a node`() {
        composeRule.setContent {
            PreviewWrapper {
                Column {
                    ScaledBadge(TAG_CHIP, fontScale = 1f)
                    ScaledBadge(TAG_STAR, fontScale = 2f)
                }
            }
        }

        listOf(TAG_CHIP, TAG_STAR).forEach { tag ->
            val texts = composeRule
                .onAllNodes(hasAnyAncestor(hasTestTag("$tag-host")), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .mapNotNull { it.config.getOrNull(SemanticsProperties.Text) }
            withClue("$tag: $texts") {
                texts.all { it.size == 1 } shouldBe true
                texts.map { it.single().text } shouldBe listOf("Requires upgrade", LABEL)
            }
        }
    }

    companion object {
        private const val TAG_CHIP = "chip"
        private const val TAG_STAR = "star"
        private const val LABEL = "PRO"
    }
}
