package eu.darken.sdmse.common.compose.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Notifications
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.Test
import testhelpers.compose.BaseComposeRobolectricTest
import kotlin.math.abs

class SettingsSwitchItemTest : BaseComposeRobolectricTest() {

    private val changes = mutableListOf<Boolean>()

    private fun setContent(
        checked: Boolean,
        enabled: Boolean = true,
        requiresUpgrade: Boolean = false,
        onUpgrade: () -> Unit = {},
    ) {
        composeRule.setContent {
            PreviewWrapper {
                SettingsSwitchItem(
                    modifier = Modifier.testTag(TAG),
                    icon = Icons.TwoTone.Notifications,
                    title = TITLE,
                    subtitle = SUBTITLE,
                    checked = checked,
                    onCheckedChange = { changes += it },
                    enabled = enabled,
                    requiresUpgrade = requiresUpgrade,
                    onUpgrade = onUpgrade,
                )
            }
        }
    }

    @Test
    fun `tapping an off row turns it on once`() {
        setContent(checked = false)

        composeRule.onNode(isToggleable()).assertIsOff().performClick()

        composeRule.runOnIdle { changes shouldBe listOf(true) }
    }

    @Test
    fun `tapping an on row turns it off once`() {
        setContent(checked = true)

        composeRule.onNode(isToggleable()).assertIsOn().performClick()

        composeRule.runOnIdle { changes shouldBe listOf(false) }
    }

    @Test
    fun `the whole row is the single switch`() {
        setContent(checked = true)

        composeRule.onAllNodes(isToggleable()).assertCountEquals(1)
        composeRule.onNode(isToggleable() and switchRole and hasText(TITLE) and hasText(SUBTITLE)).assertExists()
    }

    @Test
    fun `a switch row is a single D-pad focus stop`() {
        setContent(checked = true)

        composeRule.onAllNodes(isFocusable).assertCountEquals(1)
    }

    @Test
    fun `a disabled row ignores taps`() {
        setContent(checked = false, enabled = false)

        composeRule.onNode(isToggleable())
            .assertIsNotEnabled()
            .performTouchInput { click() }

        composeRule.runOnIdle { changes.shouldBeEmpty() }
    }

    @Test
    fun `an unlocked row leaves its on-off state to the switch semantics`() {
        setContent(checked = true)

        composeRule.onNodeWithTag(TAG)
            .assertIsOn()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test
    fun `a locked row is a plain button that opens the upgrade screen`() {
        var upgrades = 0
        setContent(checked = false, requiresUpgrade = true, onUpgrade = { upgrades++ })

        composeRule.onAllNodes(isToggleable()).assertCountEquals(0)
        composeRule.onAllNodes(isFocusable).assertCountEquals(1)
        composeRule.onNodeWithTag(TAG).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeRule.onNodeWithTag(TAG).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Off"))
        composeRule.onNodeWithTag(TAG).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text } shouldBe
            listOf(TITLE, "Requires upgrade", "PRO", SUBTITLE)

        composeRule.onNodeWithTag(TAG).performClick()

        composeRule.runOnIdle {
            upgrades shouldBe 1
            changes.shouldBeEmpty()
        }
    }

    @Test
    fun `a locked row drawn on is still a button that opens the upgrade screen`() {
        var upgrades = 0
        setContent(checked = true, requiresUpgrade = true, onUpgrade = { upgrades++ })

        composeRule.onAllNodes(isToggleable()).assertCountEquals(0)
        composeRule.onNodeWithTag(TAG).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeRule.onNodeWithTag(TAG).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "On"))
        composeRule.onNodeWithTag(TAG).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text } shouldBe
            listOf(TITLE, "Requires upgrade", "PRO", SUBTITLE)
        composeRule.onNodeWithTag(TAG).performClick()

        composeRule.runOnIdle {
            upgrades shouldBe 1
            changes.shouldBeEmpty()
        }
    }

    @Test
    fun `a row keeps D-pad focus when it becomes locked and unlocked`() {
        var locked by mutableStateOf(false)
        composeRule.setContent {
            PreviewWrapper {
                CompositionLocalProvider(LocalInputModeManager provides KeyboardInputModeManager) {
                    Column {
                        // A second focus target, so lost focus can't fall back onto the row under test.
                        SettingsSwitchItem(title = "Other", subtitle = null, checked = false, onCheckedChange = {})
                        SettingsSwitchItem(
                            modifier = Modifier.testTag(TAG),
                            title = TITLE,
                            subtitle = SUBTITLE,
                            checked = true,
                            onCheckedChange = { changes += it },
                            requiresUpgrade = locked,
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag(TAG).requestFocus().assertIsFocused()

        composeRule.runOnIdle { locked = true }
        composeRule.onAllNodes(isToggleable() and hasTestTag(TAG)).assertCountEquals(0)
        composeRule.onNodeWithTag(TAG)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertIsFocused()

        // A purchase that completes while the row is focused.
        composeRule.runOnIdle { locked = false }
        composeRule.onNode(isToggleable() and hasTestTag(TAG)).assertIsFocused()
    }

    @Test
    fun `a locked row never toggles, also without an upgrade handler`() {
        composeRule.setContent {
            PreviewWrapper {
                SettingsSwitchItem(
                    modifier = Modifier.testTag(TAG),
                    title = TITLE,
                    subtitle = SUBTITLE,
                    checked = false,
                    onCheckedChange = { changes += it },
                    requiresUpgrade = true,
                )
            }
        }

        composeRule.onAllNodes(isToggleable()).assertCountEquals(0)
        composeRule.onNodeWithTag(TAG).performClick()

        composeRule.runOnIdle { changes.shouldBeEmpty() }
    }

    @Test
    fun `the subtitle uses the full row width`() {
        setContent(checked = true)

        val rowBounds = composeRule.onNodeWithTag(TAG).getUnclippedBoundsInRoot()
        val subtitle = composeRule
            .onNode(hasText(SUBTITLE) and hasAnyAncestor(hasTestTag(TAG)), useUnmergedTree = true)
        val subtitleBounds = subtitle.getUnclippedBoundsInRoot()

        withClue("subtitle left ${subtitleBounds.left} must start at the row padding") {
            (abs((subtitleBounds.left - rowBounds.left - 16.dp).value) < 1f) shouldBe true
        }
        // The text measures its content width, so the right edge is checked through the width it may use.
        val results = mutableListOf<TextLayoutResult>()
        subtitle.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results)
        val expectedMaxWidth = with(composeRule.density) { (rowBounds.right - rowBounds.left - 32.dp).roundToPx() }
        withClue("subtitle may use the full row width up to the right padding, not stop before the switch") {
            (abs(results.first().layoutInput.constraints.maxWidth - expectedMaxWidth) <= 1) shouldBe true
        }
    }

    @Test
    fun `a tap on the panel below the row does not toggle it`() {
        composeRule.setContent {
            PreviewWrapper {
                SettingsSwitchItem(
                    title = TITLE,
                    subtitle = SUBTITLE,
                    checked = true,
                    onCheckedChange = { changes += it },
                    content = { Text(PANEL, Modifier.testTag("panel")) },
                )
            }
        }

        composeRule.onNodeWithTag("panel").performClick()
        composeRule.runOnIdle { changes.shouldBeEmpty() }

        composeRule.onNode(isToggleable()).performClick()
        composeRule.runOnIdle { changes shouldBe listOf(false) }
    }

    @Test
    fun `the row keeps D-pad focus when its panel appears and disappears`() {
        var checked by mutableStateOf(false)
        composeRule.setContent {
            PreviewWrapper {
                CompositionLocalProvider(LocalInputModeManager provides KeyboardInputModeManager) {
                    Column {
                        // A second focus target, so lost focus can't fall back onto the row under test.
                        SettingsSwitchItem(
                            title = "Other",
                            subtitle = null,
                            checked = false,
                            onCheckedChange = {},
                        )
                        SettingsSwitchItem(
                            title = TITLE,
                            subtitle = SUBTITLE,
                            checked = checked,
                            onCheckedChange = { checked = it },
                            content = if (checked) {
                                { Text(PANEL) }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
        val row = isToggleable() and hasText(TITLE)

        composeRule.onNode(row).requestFocus().assertIsFocused()

        composeRule.runOnIdle { checked = true }
        composeRule.onNodeWithText(PANEL).assertExists()
        composeRule.onNode(row).assertIsFocused()

        composeRule.runOnIdle { checked = false }
        composeRule.onNodeWithText(PANEL).assertDoesNotExist()
        composeRule.onNode(row).assertIsFocused()
    }

    @Test
    fun `a badged gated row taps through to the badge action and never toggles`() {
        var badgeClicks = 0
        composeRule.setContent {
            PreviewWrapper {
                Column {
                    SettingsBadgedSwitchItem(
                        modifier = Modifier.testTag(TAG),
                        title = TITLE,
                        subtitle = SUBTITLE,
                        checked = false,
                        onCheckedChange = { changes += it },
                        onBadgeClick = { badgeClicks++ },
                        gate = SettingGate.SetupRequired,
                    )
                }
            }
        }

        composeRule.onAllNodes(isToggleable()).assertCountEquals(0)
        composeRule.onAllNodes(isFocusable).assertCountEquals(1)
        composeRule.onNodeWithTag(TAG).performClick()

        composeRule.runOnIdle {
            badgeClicks shouldBe 1
            changes.shouldBeEmpty()
        }
    }

    private object KeyboardInputModeManager : InputModeManager {
        override val inputMode: InputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode): Boolean = false
    }

    companion object {
        private const val TAG = "row"
        private const val TITLE = "Extra notification"
        private const val SUBTITLE = "Shows a second notification"
        private const val PANEL = "Caveat"
        private val switchRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
        private val isFocusable = SemanticsMatcher.keyIsDefined(SemanticsProperties.Focused)
    }
}
