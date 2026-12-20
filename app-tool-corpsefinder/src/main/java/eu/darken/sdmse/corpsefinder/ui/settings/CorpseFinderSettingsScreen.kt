package eu.darken.sdmse.corpsefinder.ui.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.twotone.ArrowBack
import androidx.compose.material.icons.automirrored.twotone.HelpOutline
import androidx.compose.material.icons.twotone.LocalLibrary
import androidx.compose.material.icons.twotone.PhotoLibrary
import eu.darken.sdmse.common.compose.layout.SdmScaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.darken.sdmse.common.access.AccessState
import eu.darken.sdmse.common.compose.layout.SdmTooltipIconButton
import eu.darken.sdmse.common.compose.preview.Preview2
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import eu.darken.sdmse.common.compose.settings.FeatureGateState
import eu.darken.sdmse.common.compose.settings.SettingsBadgedSwitchItem
import eu.darken.sdmse.common.compose.settings.SettingsCategoryHeader
import eu.darken.sdmse.common.compose.settings.SettingsSwitchItem
import eu.darken.sdmse.common.compose.settings.rememberGateClickHandler
import eu.darken.sdmse.common.compose.settings.toSettingGate
import eu.darken.sdmse.common.error.ErrorEventHandler
import eu.darken.sdmse.common.navigation.NavigationEventHandler
import eu.darken.sdmse.corpsefinder.R
import eu.darken.sdmse.common.R as CommonR
import eu.darken.sdmse.common.ui.R as UiR

@Composable
fun CorpseFinderSettingsScreenHost(
    vm: CorpseFinderSettingsViewModel = hiltViewModel(),
) {
    ErrorEventHandler(vm)
    NavigationEventHandler(vm)
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    CorpseFinderSettingsScreen(
        state = state,
        snackbarHostState = snackbarHostState,
        onNavigateUp = vm::navUp,
        onWatcherChanged = vm::setWatcherEnabled,
        onWatcherBadgeClick = vm::onWatcherBadgeClick,
        onWatcherAutoDeleteChanged = vm::setWatcherAutoDeleteEnabled,
        onIncludeRiskKeeperChanged = vm::setIncludeRiskKeeper,
        onIncludeRiskCommonChanged = vm::setIncludeRiskCommon,
        onFilterSdcardChanged = vm::setFilterSdcardEnabled,
        onFilterPublicMediaChanged = vm::setFilterPublicMediaEnabled,
        onFilterPublicDataChanged = vm::setFilterPublicDataEnabled,
        onFilterPublicObbChanged = vm::setFilterPublicObbEnabled,
        onFilterPrivateDataChanged = vm::setFilterPrivateDataEnabled,
        onFilterDalvikCacheChanged = vm::setFilterDalvikCacheEnabled,
        onFilterArtProfilesChanged = vm::setFilterArtProfilesEnabled,
        onFilterAppLibChanged = vm::setFilterAppLibEnabled,
        onFilterAppSourceChanged = vm::setFilterAppSourceEnabled,
        onFilterAppSourcePrivateChanged = vm::setFilterAppSourcePrivateEnabled,
        onFilterAppSourceAsecChanged = vm::setFilterAppSourceAsecEnabled,
        onRootFilterBadgeClick = vm::onRootFilterBadgeClick,
        onHelp = vm::onHelpClick,
    )
}

@Composable
internal fun CorpseFinderSettingsScreen(
    state: CorpseFinderSettingsViewModel.State = CorpseFinderSettingsViewModel.State(),
    snackbarHostState: SnackbarHostState = SnackbarHostState(),
    onNavigateUp: () -> Unit = {},
    onWatcherChanged: (Boolean) -> Unit = {},
    onWatcherBadgeClick: () -> Unit = {},
    onWatcherAutoDeleteChanged: (Boolean) -> Unit = {},
    onIncludeRiskKeeperChanged: (Boolean) -> Unit = {},
    onIncludeRiskCommonChanged: (Boolean) -> Unit = {},
    onFilterSdcardChanged: (Boolean) -> Unit = {},
    onFilterPublicMediaChanged: (Boolean) -> Unit = {},
    onFilterPublicDataChanged: (Boolean) -> Unit = {},
    onFilterPublicObbChanged: (Boolean) -> Unit = {},
    onFilterPrivateDataChanged: (Boolean) -> Unit = {},
    onFilterDalvikCacheChanged: (Boolean) -> Unit = {},
    onFilterArtProfilesChanged: (Boolean) -> Unit = {},
    onFilterAppLibChanged: (Boolean) -> Unit = {},
    onFilterAppSourceChanged: (Boolean) -> Unit = {},
    onFilterAppSourcePrivateChanged: (Boolean) -> Unit = {},
    onFilterAppSourceAsecChanged: (Boolean) -> Unit = {},
    onRootFilterBadgeClick: () -> Unit = {},
    onHelp: () -> Unit = {},
) {
    val watcherSummary = stringResource(R.string.corpsefinder_watcher_summary)

    val gateClick = rememberGateClickHandler(snackbarHostState)
    val rootGate = state.rootFilterGate.toSettingGate()
    val rootBlockedMessage = stringResource(
        if (state.rootAccess == AccessState.Declined) {
            CommonR.string.access_blocked_root_declined
        } else {
            CommonR.string.access_blocked_root_unavailable
        }
    )
    val onRootGateClick: () -> Unit = {
        gateClick(state.rootFilterGate, rootBlockedMessage, onRootFilterBadgeClick)
    }

    SdmScaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(CommonR.string.corpsefinder_tool_name)) },
                navigationIcon = {
                    SdmTooltipIconButton(
                        icon = Icons.AutoMirrored.TwoTone.ArrowBack,
                        label = stringResource(CommonR.string.general_navigate_up_action),
                        onClick = onNavigateUp,
                    )
                },
                actions = {
                    SdmTooltipIconButton(
                        icon = Icons.AutoMirrored.TwoTone.HelpOutline,
                        label = stringResource(CommonR.string.general_help_action),
                        onClick = onHelp,
                    )
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = paddingValues,
        ) {
            item { SettingsCategoryHeader(text = stringResource(R.string.corpsefinder_watcher_title)) }
            item {
                SettingsSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_details_24),
                    title = stringResource(R.string.corpsefinder_watcher_title),
                    subtitle = watcherSummary,
                    // The effective state, which is off without Pro.
                    checked = state.isPro && state.isWatcherEnabled,
                    onCheckedChange = onWatcherChanged,
                    requiresUpgrade = !state.isPro,
                    onUpgrade = onWatcherBadgeClick,
                )
            }
            item {
                SettingsSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_delete_alert_24),
                    title = stringResource(R.string.corpsefinder_watcher_autodelete_title),
                    subtitle = stringResource(R.string.corpsefinder_watcher_autodelete_summary),
                    // Auto deletion only happens while the watcher runs, so without it this shows off.
                    checked = state.isPro && state.isWatcherEnabled && state.isWatcherAutoDeleteEnabled,
                    onCheckedChange = onWatcherAutoDeleteChanged,
                    // Disabled unless Pro and the watcher itself is on.
                    enabled = state.isPro && state.isWatcherEnabled,
                )
            }

            item { SettingsCategoryHeader(text = stringResource(CommonR.string.settings_category_risklevel)) }
            item {
                SettingsSwitchItem(
                    icon = Icons.TwoTone.PhotoLibrary,
                    title = stringResource(R.string.corpsefinder_settings_risk_keeper_title),
                    subtitle = stringResource(R.string.corpsefinder_settings_risk_keeper_summary),
                    checked = state.includeRiskKeeper,
                    onCheckedChange = onIncludeRiskKeeperChanged,
                )
            }
            item {
                SettingsSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_baseline_warning_24),
                    title = stringResource(R.string.corpsefinder_settings_risk_common_title),
                    subtitle = stringResource(R.string.corpsefinder_settings_risk_common_summary),
                    checked = state.includeRiskCommon,
                    onCheckedChange = onIncludeRiskCommonChanged,
                )
            }

            item { SettingsCategoryHeader(text = stringResource(CommonR.string.settings_category_filter)) }
            item {
                SettingsSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_sd_storage),
                    title = stringResource(R.string.corpsefinder_filter_sdcard_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_sdcard_summary),
                    checked = state.filterSdcardEnabled,
                    onCheckedChange = onFilterSdcardChanged,
                )
            }
            item {
                SettingsSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_sd_storage),
                    title = stringResource(R.string.corpsefinder_filter_publicmedia_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_publicmedia_summary),
                    checked = state.filterPublicMediaEnabled,
                    onCheckedChange = onFilterPublicMediaChanged,
                )
            }
            item {
                SettingsSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_sd_storage),
                    title = stringResource(R.string.corpsefinder_filter_publicdata_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_publicdata_summary),
                    checked = state.filterPublicDataEnabled,
                    onCheckedChange = onFilterPublicDataChanged,
                )
            }
            item {
                SettingsSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_game_controller_24),
                    title = stringResource(R.string.corpsefinder_filter_publicobb_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_publicobb_summary),
                    checked = state.filterPublicObbEnabled,
                    onCheckedChange = onFilterPublicObbChanged,
                )
            }
            item {
                SettingsBadgedSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_incognito_circle_24),
                    title = stringResource(R.string.corpsefinder_filter_privatedata_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_privatedata_summary),
                    checked = state.filterPrivateDataEnabled,
                    onCheckedChange = onFilterPrivateDataChanged,
                    onBadgeClick = onRootGateClick,
                    gate = rootGate,
                )
            }
            item {
                SettingsBadgedSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_turbine_24),
                    title = stringResource(R.string.corpsefinder_filter_dalvik_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_dalvik_summary),
                    checked = state.filterDalvikCacheEnabled,
                    onCheckedChange = onFilterDalvikCacheChanged,
                    onBadgeClick = onRootGateClick,
                    gate = rootGate,
                )
            }
            item {
                SettingsBadgedSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_artboard_24),
                    title = stringResource(R.string.corpsefinder_filter_artprofiles_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_artprofiles_summary),
                    checked = state.filterArtProfilesEnabled,
                    onCheckedChange = onFilterArtProfilesChanged,
                    onBadgeClick = onRootGateClick,
                    gate = rootGate,
                )
            }
            item {
                SettingsBadgedSwitchItem(
                    icon = Icons.TwoTone.LocalLibrary,
                    title = stringResource(R.string.corpsefinder_filter_applib_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_applib_summary),
                    checked = state.filterAppLibEnabled,
                    onCheckedChange = onFilterAppLibChanged,
                    onBadgeClick = onRootGateClick,
                    gate = rootGate,
                )
            }
            item {
                SettingsBadgedSwitchItem(
                    iconPainter = painterResource(CommonR.drawable.ic_app_extra_24),
                    title = stringResource(R.string.corpsefinder_filter_appsource_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_appsource_summary),
                    checked = state.filterAppSourceEnabled,
                    onCheckedChange = onFilterAppSourceChanged,
                    onBadgeClick = onRootGateClick,
                    gate = rootGate,
                )
            }
            item {
                SettingsBadgedSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_folder_key_24),
                    title = stringResource(R.string.corpsefinder_filter_appsource_private_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_appsource_private_summary),
                    checked = state.filterAppSourcePrivateEnabled,
                    onCheckedChange = onFilterAppSourcePrivateChanged,
                    onBadgeClick = onRootGateClick,
                    gate = rootGate,
                )
            }
            item {
                SettingsBadgedSwitchItem(
                    iconPainter = painterResource(UiR.drawable.ic_folder_key_24),
                    title = stringResource(R.string.corpsefinder_filter_appasec_label),
                    subtitle = stringResource(R.string.corpsefinder_filter_appasec_summary),
                    checked = state.filterAppSourceAsecEnabled,
                    onCheckedChange = onFilterAppSourceAsecChanged,
                    onBadgeClick = onRootGateClick,
                    gate = rootGate,
                )
            }
        }
    }
}

@Preview2
@Composable
private fun CorpseFinderSettingsScreenPreviewRooted() {
    PreviewWrapper {
        CorpseFinderSettingsScreen(
            state = CorpseFinderSettingsViewModel.State(
                isPro = true,
                isWatcherEnabled = true,
                rootFilterGate = FeatureGateState.AVAILABLE,
                isFilterPrivateDataAvailable = true,
            ),
        )
    }
}

@Preview2
@Composable
private fun CorpseFinderSettingsScreenPreviewFree() {
    PreviewWrapper {
        CorpseFinderSettingsScreen(
            state = CorpseFinderSettingsViewModel.State(
                isPro = false,
                isWatcherEnabled = false,
            ),
        )
    }
}
