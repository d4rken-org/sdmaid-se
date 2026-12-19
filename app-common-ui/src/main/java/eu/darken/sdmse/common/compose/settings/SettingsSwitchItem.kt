package eu.darken.sdmse.common.compose.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import eu.darken.sdmse.common.R as CommonR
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
    // A locked row is a plain button that opens the upgrade and MUST never reach onCheckedChange. Its
    // disabled switch shows [checked], so pass the effective state (off without Pro), not the stored one.
    // Being no switch, it announces that state itself.
    val lockedState = stringResource(
        if (checked) CommonR.string.general_state_on_label else CommonR.string.general_state_off_label,
    )
    SettingsBaseItem(
        icon = icon,
        iconPainter = iconPainter,
        title = title,
        onClick = if (requiresUpgrade) onUpgrade else { { onCheckedChange(!checked) } },
        checked = if (requiresUpgrade) null else checked,
        modifier = if (requiresUpgrade) modifier.semantics { stateDescription = lockedState } else modifier,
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
