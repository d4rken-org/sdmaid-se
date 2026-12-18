package eu.darken.sdmse.common.compose.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import eu.darken.sdmse.common.compose.preview.Preview2
import eu.darken.sdmse.common.compose.preview.PreviewWrapper

@Composable
fun SettingsSwitchItem(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    iconPainter: Painter? = null,
    enabled: Boolean = true,
    requiresUpgrade: Boolean = false,
    onUpgrade: () -> Unit = {},
    focusKey: String? = null,
    content: @Composable (() -> Unit)? = null,
) {
    // A locked row shows the stored state. Locked and off it is a plain button that opens the upgrade and
    // MUST never turn the feature on. Locked and on, a tap can only turn it off, then it is locked off.
    val lockedOff = requiresUpgrade && !checked
    SettingsBaseItem(
        icon = icon,
        iconPainter = iconPainter,
        title = title,
        onClick = when {
            lockedOff -> onUpgrade
            requiresUpgrade -> { { onCheckedChange(false) } }
            else -> { { onCheckedChange(!checked) } }
        },
        checked = if (lockedOff) null else checked,
        modifier = modifier,
        focusKey = focusKey,
        subtitle = subtitle,
        enabled = enabled,
        requiresUpgrade = requiresUpgrade,
        content = content,
        trailingContent = {
            CompactSwitch(
                checked = checked,
                enabled = enabled && !requiresUpgrade,
                modifier = Modifier.padding(start = 16.dp),
            )
        },
    )
}

@Preview2
@Composable
private fun SettingsSwitchItemPreview() {
    PreviewWrapper {
        Column {
            SettingsSwitchItem(
                icon = Icons.TwoTone.Settings,
                title = "Settings",
                subtitle = "General settings",
                checked = true,
                onCheckedChange = {},
            )
            SettingsSwitchItem(
                icon = Icons.TwoTone.Settings,
                title = "Disabled setting",
                subtitle = "Can't be changed right now",
                checked = false,
                onCheckedChange = {},
                enabled = false,
            )
        }
    }
}

@Preview2
@Composable
private fun SettingsSwitchItemGatedPreview() {
    PreviewWrapper {
        SettingsSwitchItem(
            icon = Icons.TwoTone.Settings,
            title = "Pro feature",
            subtitle = "Tapping opens the upgrade screen",
            checked = false,
            onCheckedChange = {},
            requiresUpgrade = true,
            onUpgrade = {},
        )
    }
}
