package eu.darken.sdmse.common.compose.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import org.junit.Test
import testhelpers.compose.BaseComposeRobolectricTest

class CompactSwitchTest : BaseComposeRobolectricTest() {

    @Test
    fun `the switch measures 39x24dp, 75 percent of the 52x32dp Material switch`() {
        composeRule.setContent {
            PreviewWrapper {
                Row {
                    CompactSwitch(modifier = Modifier.testTag(TAG), checked = true)
                }
            }
        }

        composeRule.onNodeWithTag(TAG, useUnmergedTree = true)
            .assertWidthIsEqualTo(39.dp)
            .assertHeightIsEqualTo(24.dp)
    }

    @Test
    fun `the switch is passive, the hosting row owns the toggle`() {
        composeRule.setContent {
            PreviewWrapper { CompactSwitch(checked = true) }
        }

        composeRule.onAllNodes(isToggleable(), useUnmergedTree = true).assertCountEquals(0)
    }

    companion object {
        private const val TAG = "switch"
    }
}
