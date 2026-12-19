package eu.darken.sdmse.common.compose.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.junit.Test
import testhelpers.compose.BaseComposeRobolectricTest
import kotlin.math.abs

/**
 * Guards the settings row layout: the subtitle spans the full row width and the value sits on its
 * own end-aligned line below it, so a long localized value (e.g. the Polish
 * "Automatyczne (domyślnie)") never competes with the title for horizontal space.
 *
 * [SettingsBaseItem] applies a click modifier to its outer column, which merges descendant
 * semantics — a plain text lookup resolves to the whole row, not the individual `Text`. Every
 * layout assertion here therefore runs against the unmerged tree.
 */
class SettingsPreferenceItemTest : BaseComposeRobolectricTest() {

    @Test
    fun `value renders below the subtitle at the end of the row`() {
        composeRule.setContent {
            PreviewWrapper {
                Container {
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_VALUE),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        onClick = {},
                    )
                }
            }
        }

        val subtitleBounds = subtitle(TAG_VALUE).getUnclippedBoundsInRoot()
        val valueBounds = value(TAG_VALUE).getUnclippedBoundsInRoot()
        val rowBounds = composeRule.onNodeWithTag(TAG_VALUE).getUnclippedBoundsInRoot()

        withClue("value top ${valueBounds.top} must sit below subtitle bottom ${subtitleBounds.bottom}") {
            (valueBounds.top >= subtitleBounds.bottom) shouldBe true
        }
        withClue("value right ${valueBounds.right} must end before the arrow at the row end ${rowBounds.right}") {
            (valueBounds.right - (rowBounds.right - ROW_PADDING - ARROW_SIZE)).isAbout(0.dp) shouldBe true
        }
    }

    @Test
    fun `subtitle spans the row from padding to padding, not beside the icon`() {
        composeRule.setContent {
            PreviewWrapper {
                Container {
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_VALUE),
                        icon = Icons.TwoTone.Settings,
                        title = TITLE,
                        subtitle = SUBTITLE,
                        onClick = {},
                    )
                }
            }
        }

        val subtitleBounds = subtitle(TAG_VALUE).getUnclippedBoundsInRoot()
        val rowBounds = composeRule.onNodeWithTag(TAG_VALUE).getUnclippedBoundsInRoot()

        withClue("subtitle left ${subtitleBounds.left} must start at the row padding (${rowBounds.left + ROW_PADDING})") {
            (subtitleBounds.left - (rowBounds.left + ROW_PADDING)).isAbout(0.dp) shouldBe true
        }
        // The text measures its content width, so the right edge is checked through the width it may use.
        val maxWidth = subtitle(TAG_VALUE).textLayoutResult().layoutInput.constraints.maxWidth
        val expectedMaxWidth = with(composeRule.density) { (CONTAINER_WIDTH - ROW_PADDING * 2).roundToPx() }
        withClue("subtitle max width $maxWidth must be the full row width minus padding ($expectedMaxWidth)") {
            (abs(maxWidth - expectedMaxWidth) <= 1) shouldBe true
        }
    }

    @Test
    fun `long value does not squeeze the title`() {
        composeRule.setContent {
            PreviewWrapper {
                Container {
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_PLAIN),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        onClick = {},
                    )
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_VALUE),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        onClick = {},
                    )
                }
            }
        }

        val plainTitle = title(TAG_PLAIN)
        val valuedTitle = title(TAG_VALUE)

        val plainWidth = plainTitle.getUnclippedBoundsInRoot().widthDp
        val valuedWidth = valuedTitle.getUnclippedBoundsInRoot().widthDp
        withClue("title width with value ($valuedWidth) must match the value-less row ($plainWidth)") {
            valuedWidth shouldBe plainWidth
        }

        val plainLines = plainTitle.textLayoutResult().lineCount
        val valuedLines = valuedTitle.textLayoutResult().lineCount
        withClue("title line count with value ($valuedLines) must match the value-less row ($plainLines)") {
            valuedLines shouldBe plainLines
        }
    }

    /**
     * "Not ellipsized" is asserted as "no characters were dropped": the last line's visible end
     * covers the whole string and the layout isn't height/line truncated. `hasVisualOverflow` is
     * unusable here — under Robolectric's font stack `didOverflowWidth` is true for every `Text`,
     * including the untouched title, even when a 24px line sits in a 328px constraint.
     */
    @Test
    fun `long value is not ellipsized`() {
        composeRule.setContent {
            PreviewWrapper {
                Container {
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_VALUE),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        onClick = {},
                    )
                }
            }
        }

        value(TAG_VALUE).textLayoutResult().assertNotTruncated(VALUE)
    }

    @Test
    fun `long titles are never truncated, also next to the upgrade badge`() {
        composeRule.setContent {
            PreviewWrapper {
                CompositionLocalProvider(LocalUpgradeBadgeLabel provides BADGE_LABEL) {
                    Container {
                        SettingsPreferenceItem(
                            modifier = Modifier.testTag(TAG_PLAIN),
                            title = LONG_TITLE,
                            onClick = {},
                        )
                        SettingsPreferenceItem(
                            modifier = Modifier.testTag(TAG_VALUE),
                            title = LONG_TITLE,
                            requiresUpgrade = true,
                            onClick = {},
                        )
                    }
                }
            }
        }

        listOf(TAG_PLAIN, TAG_VALUE).forEach { tag ->
            withClue("row $tag") {
                composeRule.onNode(hasText(LONG_TITLE) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
                    .textLayoutResult()
                    .assertTitleNotTruncated(LONG_TITLE)
            }
        }
    }

    @Test
    fun `merged semantics order is title, subtitle, value`() {
        composeRule.setContent {
            PreviewWrapper {
                Container {
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_VALUE),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        onClick = {},
                    )
                }
            }
        }

        mergedTexts(TAG_VALUE) shouldBe listOf(TITLE, SUBTITLE, VALUE)
    }

    @Test
    fun `upgrade badge stays on the title line and the locked value has no arrow`() {
        var clicks = 0
        var upgrades = 0
        composeRule.setContent {
            PreviewWrapper {
                CompositionLocalProvider(LocalUpgradeBadgeLabel provides BADGE_LABEL) {
                    Container {
                        SettingsPreferenceItem(
                            modifier = Modifier.testTag(TAG_VALUE),
                            title = TITLE,
                            subtitle = SUBTITLE,
                            value = VALUE,
                            requiresUpgrade = true,
                            onClick = { clicks++ },
                            onUpgrade = { upgrades++ },
                        )
                    }
                }
            }
        }

        val titleBounds = title(TAG_VALUE).getUnclippedBoundsInRoot()
        val badgeBounds = composeRule
            .onNodeWithText(BADGE_LABEL, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val valueBounds = value(TAG_VALUE).getUnclippedBoundsInRoot()
        val rowBounds = composeRule.onNodeWithTag(TAG_VALUE).getUnclippedBoundsInRoot()

        withClue("badge ($badgeBounds) must stay on the title line ($titleBounds)") {
            (badgeBounds.top < titleBounds.bottom && titleBounds.top < badgeBounds.bottom) shouldBe true
        }
        withClue("without the arrow the value right ${valueBounds.right} must reach the row padding") {
            (valueBounds.right - (rowBounds.right - ROW_PADDING)).isAbout(0.dp) shouldBe true
        }

        mergedTexts(TAG_VALUE) shouldBe listOf(TITLE, REQUIRES_UPGRADE, BADGE_LABEL, SUBTITLE, VALUE)
        composeRule.onNodeWithTag(TAG_VALUE).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))

        composeRule.onNodeWithTag(TAG_VALUE).performClick()
        composeRule.runOnIdle {
            upgrades shouldBe 1
            clicks shouldBe 0
        }
    }

    @Test
    fun `value is medium primary, dimmed when disabled`() {
        var primary = Color.Unspecified
        var expectedStyle = TextStyle.Default
        composeRule.setContent {
            PreviewWrapper {
                primary = MaterialTheme.colorScheme.primary
                expectedStyle = MaterialTheme.typography.bodyMedium
                Container {
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_VALUE),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        onClick = {},
                    )
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_DISABLED),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        enabled = false,
                        onClick = {},
                    )
                }
            }
        }

        val enabledStyle = value(TAG_VALUE).textLayoutResult().layoutInput.style
        enabledStyle.fontSize shouldBe expectedStyle.fontSize
        enabledStyle.fontWeight shouldBe FontWeight.Medium
        enabledStyle.color shouldBe primary

        val disabledStyle = value(TAG_DISABLED).textLayoutResult().layoutInput.style
        disabledStyle.fontSize shouldBe expectedStyle.fontSize
        disabledStyle.fontWeight shouldBe FontWeight.Medium
        disabledStyle.color shouldBe primary.copy(alpha = 0.38f)
    }

    @Test
    fun `the arrow is hidden on disabled rows and rows that open no picker`() {
        composeRule.setContent {
            PreviewWrapper {
                Container {
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_DISABLED),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        enabled = false,
                        onClick = {},
                    )
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_PLAIN),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        value = VALUE,
                        showValueArrow = false,
                        onClick = {},
                    )
                }
            }
        }

        listOf(TAG_DISABLED, TAG_PLAIN).forEach { tag ->
            val valueBounds = value(tag).getUnclippedBoundsInRoot()
            val rowBounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
            withClue("row $tag: without the arrow the value right ${valueBounds.right} must reach the row padding") {
                (valueBounds.right - (rowBounds.right - ROW_PADDING)).isAbout(0.dp) shouldBe true
            }
        }
    }

    @Test
    fun `at 200 percent a long title is not truncated and the badge is only the star`() {
        composeRule.setContent {
            PreviewWrapper {
                val density = LocalDensity.current.density
                CompositionLocalProvider(
                    LocalDensity provides Density(density, fontScale = 2f),
                    LocalUpgradeBadgeLabel provides BADGE_LABEL,
                ) {
                    Container {
                        SettingsPreferenceItem(
                            modifier = Modifier.testTag(TAG_VALUE),
                            title = LONG_TITLE,
                            subtitle = SUBTITLE,
                            requiresUpgrade = true,
                            onClick = {},
                        )
                    }
                }
            }
        }

        composeRule.onNode(hasText(LONG_TITLE) and hasAnyAncestor(hasTestTag(TAG_VALUE)), useUnmergedTree = true)
            .textLayoutResult()
            .assertTitleNotTruncated(LONG_TITLE)
        // The star exposes the label as semantics only, there is no drawn label text.
        composeRule.onNodeWithText(BADGE_LABEL, useUnmergedTree = true).fetchSemanticsNode()
            .config.contains(SemanticsActions.GetTextLayoutResult) shouldBe false
        mergedTexts(TAG_VALUE) shouldBe listOf(LONG_TITLE, REQUIRES_UPGRADE, BADGE_LABEL, SUBTITLE)
    }

    @Test
    fun `large font scale keeps the value below the subtitle`() {
        composeRule.setContent {
            PreviewWrapper {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                    Container {
                        SettingsPreferenceItem(
                            modifier = Modifier.testTag(TAG_VALUE),
                            title = TITLE,
                            subtitle = SUBTITLE,
                            value = VALUE,
                            onClick = {},
                        )
                    }
                }
            }
        }

        val subtitleBounds = subtitle(TAG_VALUE).getUnclippedBoundsInRoot()
        val valueBounds = value(TAG_VALUE).getUnclippedBoundsInRoot()

        withClue("value top ${valueBounds.top} must sit below subtitle bottom ${subtitleBounds.bottom}") {
            (valueBounds.top >= subtitleBounds.bottom) shouldBe true
        }
        value(TAG_VALUE).textLayoutResult().assertNotTruncated(VALUE)
    }

    @Test
    fun `RTL puts the value at the row end, which is the left edge`() {
        composeRule.setContent {
            PreviewWrapper {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Container {
                        SettingsPreferenceItem(
                            modifier = Modifier.testTag(TAG_VALUE),
                            title = TITLE,
                            subtitle = SUBTITLE,
                            value = VALUE,
                            onClick = {},
                        )
                    }
                }
            }
        }

        val subtitleBounds = subtitle(TAG_VALUE).getUnclippedBoundsInRoot()
        val valueBounds = value(TAG_VALUE).getUnclippedBoundsInRoot()
        val rowBounds = composeRule.onNodeWithTag(TAG_VALUE).getUnclippedBoundsInRoot()

        withClue("value top ${valueBounds.top} must sit below subtitle bottom ${subtitleBounds.bottom}") {
            (valueBounds.top >= subtitleBounds.bottom) shouldBe true
        }
        withClue("value left ${valueBounds.left} must start after the arrow at the row's left end") {
            (valueBounds.left - (rowBounds.left + ROW_PADDING + ARROW_SIZE)).isAbout(0.dp) shouldBe true
        }
    }

    @Test
    fun `badge and trailing control center on the first title line, not the wrapped block`() {
        composeRule.setContent {
            PreviewWrapper {
                CompositionLocalProvider(LocalUpgradeBadgeLabel provides BADGE_LABEL) {
                    Container {
                        SettingsBaseItem(
                            modifier = Modifier.testTag(TAG_VALUE),
                            // Robolectric never wraps, the line break forces the second line.
                            title = TWO_LINE_TITLE,
                            requiresUpgrade = true,
                            onClick = {},
                            trailingContent = { Box(Modifier.size(24.dp).testTag(TAG_TRAILING)) },
                        )
                    }
                }
            }
        }

        val titleNode = textIn(TAG_VALUE, TWO_LINE_TITLE)
        val layout = titleNode.textLayoutResult()
        layout.lineCount shouldBe 2
        val titleTop = titleNode.getUnclippedBoundsInRoot().top
        val firstLineCenter = titleTop + with(composeRule.density) {
            ((layout.getLineTop(0) + layout.getLineBottom(0)) / 2).toDp()
        }

        val trailing = composeRule.onNodeWithTag(TAG_TRAILING, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val badge = composeRule.onNodeWithText(REQUIRES_UPGRADE, useUnmergedTree = true).getUnclippedBoundsInRoot()
        listOf("trailing" to trailing, "badge" to badge).forEach { (name, bounds) ->
            val center = (bounds.top + bounds.bottom) / 2
            withClue("$name center $center must be the first line center $firstLineCenter") {
                (center - firstLineCenter).isAbout(0.dp) shouldBe true
            }
        }
    }

    @Test
    fun `on a disabled row the line saying why stays at full contrast`() {
        var onSurfaceVariant = Color.Unspecified
        composeRule.setContent {
            PreviewWrapper {
                onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
                Container {
                    SettingsPreferenceItem(
                        modifier = Modifier.testTag(TAG_DISABLED),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        disabledReason = REASON,
                        enabled = false,
                        onClick = {},
                    )
                }
            }
        }

        subtitle(TAG_DISABLED).textLayoutResult().layoutInput.style.color shouldBe
            onSurfaceVariant.copy(alpha = 0.38f)
        textIn(TAG_DISABLED, REASON).textLayoutResult().layoutInput.style.color shouldBe onSurfaceVariant
    }

    @Composable
    private fun Container(content: @Composable () -> Unit) {
        Column(modifier = Modifier.requiredWidth(CONTAINER_WIDTH)) { content() }
    }

    private fun textIn(rowTag: String, text: String): SemanticsNodeInteraction = composeRule.onNode(
        hasText(text) and hasAnyAncestor(hasTestTag(rowTag)),
        useUnmergedTree = true,
    )

    private fun title(rowTag: String) = textIn(rowTag, TITLE)
    private fun subtitle(rowTag: String) = textIn(rowTag, SUBTITLE)
    private fun value(rowTag: String) = textIn(rowTag, VALUE)

    private fun SemanticsNodeInteraction.textLayoutResult(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        return results.first()
    }

    /**
     * Robolectric's stub fonts never wrap, so the configuration is what guards truncation here: no line limit,
     * clip overflow (no ellipsis) and soft wrapping. Real wrapping is checked on a device.
     */
    private fun TextLayoutResult.assertNotTruncated(text: String) {
        withClue("must not be line-limited") {
            layoutInput.maxLines shouldBe Int.MAX_VALUE
        }
        layoutInput.overflow shouldBe TextOverflow.Clip
        layoutInput.softWrap shouldBe true
        didOverflowHeight shouldBe false
        withClue("last visible line must end at the full string length") {
            getLineEnd(lineCount - 1, visibleEnd = true) shouldBe text.length
        }
    }

    private fun TextLayoutResult.assertTitleNotTruncated(text: String) {
        assertNotTruncated(text)
        layoutInput.style.hyphens shouldBe Hyphens.Auto
    }

    private fun mergedTexts(rowTag: String): List<String> = composeRule
        .onNodeWithTag(rowTag)
        .fetchSemanticsNode()
        .config[SemanticsProperties.Text]
        .map { it.text }

    private val DpRect.widthDp: Dp get() = right - left

    private fun Dp.isAbout(other: Dp) = abs((this - other).value) < 1f

    companion object {
        private val CONTAINER_WIDTH = 360.dp
        private val ROW_PADDING = 16.dp
        private val ARROW_SIZE = 20.dp
        private const val TAG_PLAIN = "row-plain"
        private const val TAG_VALUE = "row-value"
        private const val TAG_DISABLED = "row-disabled"
        private const val TITLE = "Wykrywanie systemu operacyjnego"
        private const val LONG_TITLE = "Datenschutzeinstellungsverwaltungsoberfläche für " +
            "Hintergrundbenachrichtigungsberechtigungen und Speicherplatzoptimierung"
        private const val VALUE = "Automatyczne (domyślnie)"
        private const val SUBTITLE = "Automatyzacja oparta na usłudze ułatwień dostępu może się nie " +
            "powieść, jeśli SD Maid nie wykryje poprawnie systemu operacyjnego."
        private const val BADGE_LABEL = "Ulepszenie do wersji Pro"
        private const val REQUIRES_UPGRADE = "Requires upgrade"
        private const val TWO_LINE_TITLE = "Deinstallations-\nBeobachter"
        private const val REASON = "Requires Android 12 or newer."
        private const val TAG_TRAILING = "trailing"
    }
}
