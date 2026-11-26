package eu.darken.sdmse.appcontrol.ui.list.actions.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import eu.darken.sdmse.appcontrol.R
import eu.darken.sdmse.appcontrol.ui.list.actions.items.AppActionItem.Info.ApkHash
import eu.darken.sdmse.common.compose.preview.Preview2
import eu.darken.sdmse.common.compose.preview.PreviewWrapper

@Composable
fun AppActionInfoApkHashRow(
    modifier: Modifier = Modifier,
    state: ApkHash.State,
    isSplitInstall: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (state is ApkHash.State.Ready) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.TwoTone.Tag,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.appcontrol_apk_hash_label),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            when (state) {
                is ApkHash.State.Ready -> Text(
                    text = state.sha256,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                ApkHash.State.Loading -> Text(
                    text = stringResource(R.string.appcontrol_apk_hash_loading_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                ApkHash.State.Failed -> Text(
                    text = stringResource(R.string.appcontrol_apk_hash_unavailable_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isSplitInstall) {
                Text(
                    text = stringResource(R.string.appcontrol_apk_hash_split_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Preview2
@Composable
private fun AppActionInfoApkHashRowPreview() {
    PreviewWrapper {
        Column {
            AppActionInfoApkHashRow(
                state = ApkHash.State.Ready(
                    sha256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                ),
                isSplitInstall = true,
                onClick = {},
            )
            AppActionInfoApkHashRow(
                state = ApkHash.State.Loading,
                isSplitInstall = false,
                onClick = {},
            )
            AppActionInfoApkHashRow(
                state = ApkHash.State.Failed,
                isSplitInstall = false,
                onClick = {},
            )
        }
    }
}
