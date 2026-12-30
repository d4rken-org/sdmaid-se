package eu.darken.sdmse.common.compose.layout

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import eu.darken.sdmse.common.compose.preview.Preview2
import eu.darken.sdmse.common.compose.preview.PreviewWrapper

/**
 * [start] on the leading and [end] on the trailing edge of one line while both fit at their natural
 * width. Otherwise (large font, long translation) [end] moves to its own line, end-aligned, so neither
 * gets squeezed into a narrow column as a plain Row squeezes whatever it measures last.
 * Expects exactly one layout node from each slot.
 */
@Composable
fun SdmStartEndWrapRow(
    modifier: Modifier = Modifier,
    start: @Composable () -> Unit,
    end: @Composable () -> Unit,
) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            start()
            end()
        },
    ) { measurables, constraints ->
        val horizontalGap = 8.dp.roundToPx()
        val verticalGap = 4.dp.roundToPx()
        val loose = constraints.copy(minWidth = 0, minHeight = 0)

        val endPlaceable = measurables[1].measure(loose)
        val startWidth = measurables[0].maxIntrinsicWidth(Constraints.Infinity)
        val oneLineWidth = startWidth + horizontalGap + endPlaceable.width
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else oneLineWidth

        if (oneLineWidth <= width) {
            val startPlaceable = measurables[0].measure(
                loose.copy(maxWidth = width - horizontalGap - endPlaceable.width),
            )
            val height = maxOf(startPlaceable.height, endPlaceable.height)
            layout(width, height) {
                startPlaceable.placeRelative(0, (height - startPlaceable.height) / 2)
                endPlaceable.placeRelative(width - endPlaceable.width, (height - endPlaceable.height) / 2)
            }
        } else {
            val startPlaceable = measurables[0].measure(loose)
            val gap = if (startPlaceable.height > 0) verticalGap else 0
            layout(width, startPlaceable.height + gap + endPlaceable.height) {
                startPlaceable.placeRelative(0, 0)
                endPlaceable.placeRelative(width - endPlaceable.width, startPlaceable.height + gap)
            }
        }
    }
}

@Preview2
@Composable
private fun SdmStartEndWrapRowPreview() {
    PreviewWrapper {
        SdmStartEndWrapRow(
            start = { TextButton(onClick = {}) { Text("Remove") } },
            end = { OutlinedButton(onClick = {}) { Text("Edit schedule") } },
        )
    }
}

@Preview(showBackground = true, widthDp = 240, fontScale = 2f)
@Composable
private fun SdmStartEndWrapRowLargeFontPreview() {
    PreviewWrapper {
        SdmStartEndWrapRow(
            start = { TextButton(onClick = {}) { Text("Remove") } },
            end = { OutlinedButton(onClick = {}) { Text("Edit schedule") } },
        )
    }
}
