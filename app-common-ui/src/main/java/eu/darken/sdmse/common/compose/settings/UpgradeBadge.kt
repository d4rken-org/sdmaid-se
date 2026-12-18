package eu.darken.sdmse.common.compose.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Stars
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import eu.darken.sdmse.common.R as CommonR
import eu.darken.sdmse.common.compose.preview.Preview2
import eu.darken.sdmse.common.compose.preview.PreviewWrapper

/**
 * Flavor-specific label shown inside [UpgradeBadge]. Provided at the app composition root
 * (MainActivity) so [UpgradeBadge] can resolve the right string without importing app's R class.
 * Default "PRO" covers previews and any composition that forgets to provide an override.
 */
val LocalUpgradeBadgeLabel = staticCompositionLocalOf { "PRO" }

/**
 * Pro/upgrade indicator next to a settings row title: a tonal chip with star and label, or only the
 * star from [ICON_ONLY_FONT_SCALE] on, so large text keeps room for the title. TalkBack reads
 * "Requires upgrade, PRO" in both forms. Pure presentation, taps are handled by the hosting row.
 */
@Composable
fun UpgradeBadge(
    modifier: Modifier = Modifier,
    label: String = LocalUpgradeBadgeLabel.current,
) {
    val density = LocalDensity.current
    val requiresUpgrade = stringResource(CommonR.string.general_requires_upgrade_label)
    // Two nodes with one text each, like the chip: Android's accessibility node only takes the first
    // entry of a node's text list (Compose UI 1.12, getInfoText), so one node with both would drop the label.
    if (density.fontScale >= ICON_ONLY_FONT_SCALE) {
        Box(modifier = modifier.semantics { text = AnnotatedString(requiresUpgrade) }) {
            Icon(
                imageVector = Icons.TwoTone.Stars,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .semantics { text = AnnotatedString(label) }
                    .size(density.spToDp(18.sp)),
            )
        }
        return
    }

    Row(
        modifier = modifier
            // The label Text below adds "PRO" after this.
            .semantics { text = AnnotatedString(requiresUpgrade) }
            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
            .padding(
                start = density.spToDp(3.sp),
                top = density.spToDp(2.sp),
                end = density.spToDp(7.sp),
                bottom = density.spToDp(2.sp),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.TwoTone.Stars,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(density.spToDp(14.sp)),
        )
        Spacer(Modifier.width(density.spToDp(3.sp)))
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                lineHeight = 16.sp,
                letterSpacing = 0.5.sp,
            ),
            maxLines = 1,
        )
    }
}

const val ICON_ONLY_FONT_SCALE = 1.5f

private fun Density.spToDp(value: TextUnit) = value.toDp()

@Preview2
@Composable
private fun UpgradeBadgePreview() {
    PreviewWrapper {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            UpgradeBadge()
            UpgradeBadge(label = "FOSS")
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                UpgradeBadge()
            }
        }
    }
}
