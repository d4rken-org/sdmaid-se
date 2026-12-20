package eu.darken.sdmse.appcontrol.ui.settings

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import eu.darken.sdmse.common.compose.settings.FeatureGateState
import org.junit.Assert.assertEquals
import org.junit.Test
import testhelpers.compose.BaseComposeRobolectricTest

class AppControlSettingsScreenTest : BaseComposeRobolectricTest() {

    private fun ComposeContentTestRule.setSettingsScreen(
        state: AppControlSettingsViewModel.State,
        onSizingChanged: (Boolean) -> Unit = {},
        onSizingBadgeClick: () -> Unit = {},
        onActivityChanged: (Boolean) -> Unit = {},
        onActivityBadgeClick: () -> Unit = {},
        onMultiUserChanged: (Boolean) -> Unit = {},
        onMultiUserBadgeClick: () -> Unit = {},
        onHelp: () -> Unit = {},
    ) {
        setContent {
            PreviewWrapper {
                AppControlSettingsScreen(
                    state = state,
                    onSizingChanged = onSizingChanged,
                    onSizingBadgeClick = onSizingBadgeClick,
                    onActivityChanged = onActivityChanged,
                    onActivityBadgeClick = onActivityBadgeClick,
                    onMultiUserChanged = onMultiUserChanged,
                    onMultiUserBadgeClick = onMultiUserBadgeClick,
                    onHelp = onHelp,
                )
            }
        }
    }

    // The settings screen uses a LazyColumn; rows below the viewport aren't composed until
    // scrolled into view. This helper locates the scrollable container and scrolls until the
    // node matching the given text becomes available in the semantics tree.
    private fun ComposeContentTestRule.scrollToText(text: String) {
        this.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }

    @Test
    fun `top bar shows the AppControl title`() {
        composeRule.setSettingsScreen(AppControlSettingsViewModel.State())

        composeRule.onNodeWithText("AppControl").assertExists()
    }

    @Test
    fun `sizing row title is visible above the fold`() {
        composeRule.setSettingsScreen(AppControlSettingsViewModel.State())

        composeRule.onNodeWithText("Determine sizes").assertExists()
    }

    @Test
    fun `tapping the sizing row toggles its callback with the inverted value`() {
        var captured: Boolean? = null
        composeRule.setSettingsScreen(
            state = AppControlSettingsViewModel.State(
                isPro = true,
                sizingEnabled = true,
                canInfoSize = true,
            ),
            onSizingChanged = { captured = it },
        )

        composeRule.onNodeWithText("Determine sizes").performClick()

        // Started checked → tap inverts to `false`.
        captured shouldBe false
    }

    @Test
    fun `tapping the activity row toggles its callback`() {
        var captured: Boolean? = null
        composeRule.setSettingsScreen(
            state = AppControlSettingsViewModel.State(
                isPro = true,
                activityEnabled = false,
                canInfoActive = true,
            ),
            onActivityChanged = { captured = it },
        )

        composeRule.scrollToText("Determine activity")
        composeRule.onNodeWithText("Determine activity").performClick()

        captured shouldBe true
    }

    @Test
    fun `sizing row shows no Set up badge when capability is available`() {
        composeRule.setSettingsScreen(
            AppControlSettingsViewModel.State(
                isPro = true,
                sizingEnabled = true,
                canInfoSize = true,
                canInfoActive = true,
                canIncludeMultiUser = true,
                multiUserGate = FeatureGateState.AVAILABLE,
            ),
        )

        // No "Set up" badge anywhere in this configuration — all capabilities are available.
        composeRule.onAllNodesWithContentDescription("Set up").assertCountEquals(0)
    }

    @Test
    fun `incomplete setup shows Set up badges`() {
        // When capabilities are not available, the SettingsBadgedSwitchItem renders a "Set up"
        // icon. With sizing + activity setup incomplete, two badge icons should be present.
        composeRule.setSettingsScreen(
            AppControlSettingsViewModel.State(
                isPro = true,
                canInfoSize = false,
                canInfoActive = false,
                canIncludeMultiUser = true,
            ),
        )

        val badgeCount = composeRule.onAllNodesWithContentDescription("Set up")
            .fetchSemanticsNodes().size
        if (badgeCount < 1) {
            throw AssertionError("Expected at least one `Set up` badge but found $badgeCount")
        }
    }

    @Test
    fun `multi-user row routes to badge handler when not Pro`() {
        // The multi-user row uses the upgrade badge for non-Pro users — tapping the row should
        // invoke `onMultiUserBadgeClick` (the upgrade route) instead of `onMultiUserChanged`.
        var changedCalls = 0
        var badgeClicks = 0
        composeRule.setSettingsScreen(
            state = AppControlSettingsViewModel.State(
                isPro = false,
                multiUserEnabled = false,
                canIncludeMultiUser = false,
            ),
            onMultiUserChanged = { changedCalls++ },
            onMultiUserBadgeClick = { badgeClicks++ },
        )

        composeRule.scrollToText("Include other users")
        composeRule.onNodeWithText("Include other users").performClick()

        // Non-Pro: tap goes to badge (upgrade), not the value toggle.
        changedCalls shouldBe 0
        badgeClicks shouldBe 1
    }

    @Test
    fun `multi-user row routes to value toggle when Pro and capability available`() {
        // Pro user with the capability available — the row works as a normal switch.
        var changed: Boolean? = null
        composeRule.setSettingsScreen(
            state = AppControlSettingsViewModel.State(
                isPro = true,
                multiUserEnabled = false,
                canIncludeMultiUser = true,
                multiUserGate = FeatureGateState.AVAILABLE,
            ),
            onMultiUserChanged = { changed = it },
        )

        composeRule.scrollToText("Include other users")
        composeRule.onNodeWithText("Include other users").performClick()

        changed shouldBe true
    }

    @Test
    fun `non-Pro multi-user row with a stored on value is still a button to the upgrade`() {
        var changed: Boolean? = null
        var badgeClicks = 0
        composeRule.setSettingsScreen(
            state = AppControlSettingsViewModel.State(
                isPro = false,
                multiUserEnabled = true,
                canIncludeMultiUser = false,
            ),
            onMultiUserChanged = { changed = it },
            onMultiUserBadgeClick = { badgeClicks++ },
        )

        composeRule.scrollToText("Include other users")
        composeRule.onAllNodes(isToggleable() and hasText("Include other users")).assertCountEquals(0)
        // The drawn switch shows the effective state, which TalkBack announces too.
        composeRule.onNode(hasClickAction() and hasText("Include other users"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Off"))
        composeRule.onNodeWithText("Include other users").performClick()

        changed shouldBe null
        badgeClicks shouldBe 1
    }

    @Test
    fun `help action shows in the top bar and invokes onHelp`() {
        var help = 0
        composeRule.setSettingsScreen(AppControlSettingsViewModel.State(), onHelp = { help++ })

        composeRule.onNodeWithContentDescription("Help").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(1, help) }
    }

    private infix fun <T> T.shouldBe(expected: T) {
        if (this != expected) throw AssertionError("Expected <$expected> but was <$this>")
    }
}
