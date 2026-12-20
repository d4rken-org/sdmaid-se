package eu.darken.sdmse.common.compose.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.darken.sdmse.common.compose.focus.dpadFocusMemoryItem
import eu.darken.sdmse.common.compose.preview.Preview2
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import kotlin.math.roundToInt

/**
 * @param checked non-null turns the whole row into one switch toggle; [onClick] is its action.
 * @param stateDescription read by screen readers for a row that shows a state without being a switch.
 * @param disabledReason a line saying why the row is disabled; unlike the rest it is not dimmed.
 * @param showValueArrow whether [value] opens a picker; the arrow also needs [enabled] and no [requiresUpgrade].
 * @param content a panel below the row, outside the row's tap target.
 */
@Composable
fun SettingsBaseItem(
    modifier: Modifier = Modifier,
    title: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    iconTinted: Boolean = true,
    iconTint: Color? = null,
    iconSize: Dp = 24.dp,
    subtitle: String? = null,
    disabledReason: String? = null,
    value: String? = null,
    enabled: Boolean = true,
    requiresUpgrade: Boolean = false,
    showValueArrow: Boolean = true,
    checked: Boolean? = null,
    stateDescription: String? = null,
    onLongClick: (() -> Unit)? = null,
    focusKey: String? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    content: @Composable (() -> Unit)? = null,
) {
    require(checked == null || onLongClick == null) { "A toggleable row can't have a long-press action" }

    val role = when {
        checked != null -> Role.Switch
        // A locked row only opens the upgrade screen.
        requiresUpgrade -> Role.Button
        else -> null
    }
    // One click element for switch, button and plain rows, so a switch that becomes locked while focused
    // keeps its focus (SettingsSwitchItemTest pins this).
    val interaction = if (onLongClick != null) {
        Modifier
            .combinedClickable(enabled = enabled, role = role, onClick = onClick, onLongClick = onLongClick)
            .semantics { if (stateDescription != null) this.stateDescription = stateDescription }
    } else {
        Modifier
            .clickable(enabled = enabled, role = role, onClick = onClick)
            .semantics {
                if (checked != null) toggleableState = ToggleableState(checked)
                if (stateDescription != null) this.stateDescription = stateDescription
            }
    }

    // One structure whether or not there is a panel, so a panel appearing on toggle doesn't recreate
    // the row and drop its focus (SettingsSwitchItemTest pins this).
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                // Before the click/toggle modifier so the requester/observer attach to the row's focus
                // target. Keyed by title unless the caller overrides (rows with dynamic titles).
                .dpadFocusMemoryItem(focusKey ?: title)
                .then(interaction)
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            RowContent(
                title = title,
                icon = icon,
                iconPainter = iconPainter,
                iconTinted = iconTinted,
                iconTint = iconTint,
                iconSize = iconSize,
                subtitle = subtitle,
                disabledReason = disabledReason,
                value = value,
                enabled = enabled,
                requiresUpgrade = requiresUpgrade,
                showValueArrow = showValueArrow && enabled && !requiresUpgrade,
                trailingContent = trailingContent,
            )
        }
        if (content != null) {
            Box(modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun ColumnScope.RowContent(
    title: String,
    icon: ImageVector?,
    iconPainter: Painter?,
    iconTinted: Boolean,
    iconTint: Color?,
    iconSize: Dp,
    subtitle: String?,
    disabledReason: String?,
    value: String?,
    enabled: Boolean,
    requiresUpgrade: Boolean,
    showValueArrow: Boolean,
    trailingContent: @Composable (() -> Unit)?,
) {
    val contentAlpha = if (enabled) 1f else DISABLED_ALPHA
    val hasIcon = icon != null || iconPainter != null
    val tint = when {
        iconTint != null -> iconTint.copy(alpha = iconTint.alpha * contentAlpha)
        iconTinted -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha)
        else -> Color.Unspecified
    }
    val iconModifier = Modifier
        .size(iconSize)
        .then(if (tint == Color.Unspecified) Modifier.alpha(contentAlpha) else Modifier)

    // Icon, badge and trailing control center on the title's first line, not on the wrapped title block.
    // Written by the title's text layout, read when its layout reports the alignment line in the same pass.
    val firstLineCenter = remember { IntArray(1) }
    Row {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = iconModifier.alignBy { it.measuredHeight / 2 },
                tint = tint,
            )
        } else if (iconPainter != null) {
            Icon(
                painter = iconPainter,
                contentDescription = null,
                modifier = iconModifier.alignBy { it.measuredHeight / 2 },
                tint = tint,
            )
        }

        Row(
            modifier = Modifier
                .weight(1f)
                .alignBy(TitleFirstLineCenter)
                .padding(start = if (hasIcon) 16.dp else 0.dp),
        ) {
            Text(
                text = title,
                // Long German compounds at large font sizes otherwise break at an arbitrary letter
                style = MaterialTheme.typography.bodyLarge.copy(hyphens = Hyphens.Auto),
                fontWeight = FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                onTextLayout = { firstLineCenter[0] = ((it.getLineTop(0) + it.getLineBottom(0)) / 2).roundToInt() },
                modifier = Modifier
                    .weight(1f, fill = false)
                    .alignBy(TitleFirstLineCenter)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height, mapOf(TitleFirstLineCenter to firstLineCenter[0])) {
                            placeable.place(0, 0)
                        }
                    },
            )
            if (requiresUpgrade) {
                Spacer(Modifier.width(6.dp))
                UpgradeBadge(
                    modifier = Modifier
                        .alignBy { it.measuredHeight / 2 }
                        .alpha(contentAlpha),
                )
            }
        }

        if (trailingContent != null) {
            Box(modifier = Modifier.alignBy { it.measuredHeight / 2 }) { trailingContent() }
        }
    }

    if (subtitle != null) {
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
            modifier = Modifier.padding(top = 6.dp),
        )
    }

    if (disabledReason != null) {
        // Says why the row is disabled, so it stays readable on a dimmed row.
        Text(
            text = disabledReason,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }

    if (value != null) {
        val valueColor = MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = valueColor,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (showValueArrow) {
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = valueColor,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

private const val DISABLED_ALPHA = 0.38f

private val TitleFirstLineCenter = HorizontalAlignmentLine(merger = { old, _ -> old })

@Preview2
@Composable
private fun SettingsBaseItemPreview() {
    PreviewWrapper {
        Column {
            SettingsBaseItem(
                title = "Simple Item",
                subtitle = "This is a simple item without icon",
                onClick = {},
            )
            SettingsBaseItem(
                title = "Base Item",
                subtitle = "This is a base settings item",
                onClick = {},
                icon = Icons.TwoTone.Settings,
                trailingContent = {
                    Text(
                        text = "Trailing",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            SettingsBaseItem(
                title = "Pro-gated item",
                subtitle = "Shows upgrade badge next to the title",
                value = "Default",
                onClick = {},
                icon = Icons.TwoTone.Settings,
                requiresUpgrade = true,
            )
            SettingsBaseItem(
                title = "Wykrywanie systemu operacyjnego",
                value = "Automatyczne (domyślnie)",
                subtitle = "Automatyzacja oparta na usłudze ułatwień dostępu może się nie powieść, " +
                    "jeśli SD Maid nie wykryje poprawnie systemu operacyjnego.",
                onClick = {},
                icon = Icons.TwoTone.Settings,
            )
            SettingsBaseItem(
                title = "Disabled item",
                subtitle = "Content is drawn at 38% opacity",
                value = "Value",
                enabled = false,
                onClick = {},
                icon = Icons.TwoTone.Settings,
            )
        }
    }
}
