package eu.darken.sdmse.common.compose.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import eu.darken.sdmse.common.compose.preview.Preview2
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import kotlin.math.roundToInt

/**
 * A passive [Switch] drawn at 75% (39x24dp) so it fits a single title line. The hosting row owns
 * the click and the semantics.
 */
@Composable
internal fun CompactSwitch(
    modifier: Modifier = Modifier,
    checked: Boolean,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = null,
        enabled = enabled,
        modifier = modifier.scaledLayout(SWITCH_SCALE),
    )
}

private const val SWITCH_SCALE = 0.75f

// scale() only affects drawing; this also shrinks the measured size.
private fun Modifier.scaledLayout(scale: Float) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    val width = (placeable.width * scale).roundToInt()
    val height = (placeable.height * scale).roundToInt()
    layout(width, height) {
        placeable.placeWithLayer(
            x = (width - placeable.width) / 2,
            y = (height - placeable.height) / 2,
        ) {
            scaleX = scale
            scaleY = scale
        }
    }
}

@Preview2
@Composable
private fun CompactSwitchPreview() {
    PreviewWrapper {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompactSwitch(checked = true)
            CompactSwitch(checked = false)
            CompactSwitch(checked = true, enabled = false)
        }
    }
}
