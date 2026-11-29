package eu.darken.sdmse.stats.ui.spacehistory

import android.text.format.Formatter
import android.widget.PopupWindow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.twotone.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import eu.darken.sdmse.common.compose.layout.SdmScaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.darken.sdmse.common.R as CommonR
import eu.darken.sdmse.common.compose.dialog.SdmConfirmDialog
import eu.darken.sdmse.common.compose.dialog.SdmDialogAction
import eu.darken.sdmse.common.compose.layout.SdmTooltipIconButton
import eu.darken.sdmse.common.compose.preview.Preview2
import eu.darken.sdmse.common.compose.preview.PreviewWrapper
import eu.darken.sdmse.common.error.ErrorEventHandler
import eu.darken.sdmse.common.navigation.NavigationEventHandler
import eu.darken.sdmse.common.stats.R
import eu.darken.sdmse.stats.ui.SpaceHistoryRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.absoluteValue

internal object SpaceHistoryScreenTags {
    const val CURRENT_FREE_ROW = "space_history_current_free_row"
}

@Composable
fun SpaceHistoryScreenHost(
    route: SpaceHistoryRoute,
    vm: SpaceHistoryViewModel = hiltViewModel(),
) {
    ErrorEventHandler(vm)
    NavigationEventHandler(vm)

    LaunchedEffect(Unit) { vm.setInitialStorageId(route.storageId) }

    SpaceHistoryScreen(
        stateSource = vm.state,
        onNavigateUp = vm::navUp,
        onSelectRange = vm::selectRange,
        onSelectStorage = vm::selectStorage,
        onDeleteStorage = vm::deleteStorage,
        onOpenUpgrade = vm::openUpgrade,
    )
}

@Composable
internal fun SpaceHistoryScreen(
    stateSource: StateFlow<SpaceHistoryViewModel.State> = MutableStateFlow(SpaceHistoryViewModel.State()),
    onNavigateUp: () -> Unit = {},
    onSelectRange: (SpaceHistoryViewModel.Range) -> Unit = {},
    onSelectStorage: (String) -> Unit = {},
    onDeleteStorage: (String) -> Unit = {},
    onOpenUpgrade: () -> Unit = {},
) {
    val state by stateSource.collectAsStateWithLifecycle()
    var pendingDeleteStorageId by remember { mutableStateOf<String?>(null) }

    SdmScaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.stats_space_history_title)) },
                navigationIcon = {
                    SdmTooltipIconButton(
                        icon = Icons.AutoMirrored.TwoTone.ArrowBack,
                        label = stringResource(CommonR.string.general_navigate_up_action),
                        onClick = onNavigateUp,
                    )
                },
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SpaceHistoryChart(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp),
                snapshots = state.snapshots,
                reports = state.reportMarkers,
            )

            Text(
                text = stringResource(R.string.stats_space_history_range_title),
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                state.visibleRanges.forEach { range ->
                    RangeChip(
                        selected = state.selectedRange == range,
                        enabled = range == SpaceHistoryViewModel.Range.DAYS_7 || state.isPro,
                        label = stringResource(range.labelRes),
                        onClick = { onSelectRange(range) },
                    )
                }
            }

            if (state.storages.size > 1) {
                Text(
                    text = stringResource(R.string.stats_space_history_storage_title),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            if (state.storages.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val context = LocalContext.current
                    state.storages.forEach { storage ->
                        StorageChip(
                            isSelected = storage.id == state.selectedStorageId,
                            label = storage.label.get(context),
                            onClick = { onSelectStorage(storage.id) },
                            onLongClick = { pendingDeleteStorageId = storage.id },
                        )
                    }
                }
            }

            StatsCard(state = state)

            if (state.showUpgradePrompt) {
                UpgradeCard(onUpgradeClick = onOpenUpgrade)
            }
        }
    }

    pendingDeleteStorageId?.let { storageId ->
        SdmConfirmDialog(
            title = stringResource(R.string.stats_space_history_delete_storage_title),
            message = stringResource(R.string.stats_space_history_delete_storage_desc),
            onDismissRequest = { pendingDeleteStorageId = null },
            positive = SdmDialogAction(
                label = stringResource(CommonR.string.general_delete_action),
                onClick = {
                    onDeleteStorage(storageId)
                    pendingDeleteStorageId = null
                },
            ),
            negative = SdmDialogAction(
                label = stringResource(CommonR.string.general_cancel_action),
                onClick = { pendingDeleteStorageId = null },
            ),
        )
    }
}

@Composable
private fun RangeChip(
    selected: Boolean,
    enabled: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        enabled = enabled,
        colors = FilterChipDefaults.filterChipColors(),
    )
}

@Composable
private fun StorageChip(
    isSelected: Boolean,
    label: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    // A Material3 FilterChip always installs its own selectable clickable (via the Surface(onClick)
    // overload). Layering combinedClickable on top of that stacks two competing gesture detectors on
    // the same node, which swallows the long-press (and is flaky for the tap too). Instead we render
    // the flat-FilterChip visual ourselves and own the gesture with a single combinedClickable on one
    // node: onClick selects the storage, onLongClick opens the delete dialog. We restore the chip's
    // accessibility contract a plain container would otherwise lose — Role.RadioButton + a `selected`
    // semantic so TalkBack announces the current storage, a labelled long-click action (the only entry
    // to delete), and minimumInteractiveComponentSize() for a 48dp touch target. Colors mirror
    // FilterChipTokens (selected: secondaryContainer; unselected: transparent + outlineVariant border).
    val shape = MaterialTheme.shapes.small
    val containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    val labelColor = if (isSelected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderModifier = if (isSelected) {
        Modifier
    } else {
        Modifier.border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), shape)
    }
    val deleteLabel = stringResource(R.string.stats_space_history_delete_storage_title)
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .then(borderModifier)
            .background(containerColor)
            .combinedClickable(
                role = Role.RadioButton,
                onLongClickLabel = deleteLabel,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics { selected = isSelected }
            .heightIn(min = 32.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = labelColor,
        )
    }
}

@Composable
private fun SpaceHistoryChart(
    modifier: Modifier = Modifier,
    snapshots: List<eu.darken.sdmse.stats.core.db.SpaceSnapshotEntity>,
    reports: List<eu.darken.sdmse.stats.core.db.ReportEntity>,
) {
    val labelColorArgb = MaterialTheme.colorScheme.onSurface.toArgb()
    // Track the live tooltip popup so it can be dismissed when the chart leaves composition
    // (back-press / navigation) — the legacy Fragment dismissed it in onDestroyView().
    val activePopup = remember { mutableStateOf<PopupWindow?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            activePopup.value?.dismiss()
            activePopup.value = null
        }
    }
    // The replaced popup's dismiss listener would clear the selection the new popup was opened for.
    fun replacePopup(next: PopupWindow) {
        activePopup.value?.apply {
            setOnDismissListener(null)
            dismiss()
        }
        activePopup.value = next
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            SpaceHistoryChartView(context).apply {
                setLabelColor(labelColorArgb)
                setOnMarkerTapListener { report, screenX, screenY ->
                    replacePopup(SpaceHistoryMarkerTooltip.show(this, report, screenX, screenY))
                }
                setOnReadingTapListener { snapshot, screenX, screenY ->
                    replacePopup(SpaceHistoryMarkerTooltip.showReading(this, snapshot, screenX, screenY))
                }
                // The popup sits at screen coordinates of the old layout, so a resize dismisses it.
                addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                    if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                        activePopup.value?.dismiss()
                        activePopup.value = null
                    }
                }
            }
        },
        update = { chart ->
            chart.setLabelColor(labelColorArgb)
            // Data-identity guard: only push when the underlying list reference changes so
            // the selection isn't reset on unrelated recompositions.
            val tag = chart.tag as? ChartDataTag
            val snapshotsChanged = tag?.snapshots !== snapshots
            val reportsChanged = tag?.reports !== reports
            if (snapshotsChanged || reportsChanged) {
                activePopup.value?.dismiss()
                activePopup.value = null
            }
            if (snapshotsChanged) chart.setData(snapshots)
            if (reportsChanged) chart.setReports(reports)
            chart.tag = ChartDataTag(snapshots, reports)
        },
    )
}

private data class ChartDataTag(
    val snapshots: List<eu.darken.sdmse.stats.core.db.SpaceSnapshotEntity>,
    val reports: List<eu.darken.sdmse.stats.core.db.ReportEntity>,
)

@Composable
private fun StatsCard(state: SpaceHistoryViewModel.State) {
    val context = LocalContext.current
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                StatsRow(
                    modifier = Modifier
                        .weight(1f)
                        .testTag(SpaceHistoryScreenTags.CURRENT_FREE_ROW),
                    label = stringResource(R.string.stats_space_history_current_free_label),
                    value = state.currentFree?.let { Formatter.formatShortFileSize(context, it) } ?: "-",
                )
                StatsRow(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.stats_space_history_current_used_label),
                    value = state.currentUsed?.let { Formatter.formatShortFileSize(context, it) } ?: "-",
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                StatsRow(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.stats_space_history_min_label),
                    value = state.minUsed?.let { Formatter.formatShortFileSize(context, it) } ?: "-",
                )
                StatsRow(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.stats_space_history_max_label),
                    value = state.maxUsed?.let { Formatter.formatShortFileSize(context, it) } ?: "-",
                )
            }
            val deltaText = state.deltaUsed?.let { delta ->
                val absDelta = Formatter.formatShortFileSize(context, delta.absoluteValue)
                val signed = when {
                    delta > 0 -> "+$absDelta"
                    delta < 0 -> "-$absDelta"
                    else -> absDelta
                }
                stringResource(
                    R.string.stats_space_history_delta_in_x,
                    signed,
                    stringResource(state.selectedRange.labelRes),
                )
            } ?: "-"
            val deltaColor = when {
                state.deltaUsed == null -> MaterialTheme.colorScheme.onSurfaceVariant
                state.deltaUsed!! > 0 -> MaterialTheme.colorScheme.error
                state.deltaUsed!! < 0 -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            StatsRow(
                label = stringResource(R.string.stats_space_history_delta_label),
                value = deltaText,
                valueColor = deltaColor,
            )
        }
    }
}

@Composable
private fun StatsRow(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = valueColor,
        )
    }
}

@Composable
private fun UpgradeCard(onUpgradeClick: () -> Unit) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.stats_space_history_upgrade_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(R.string.stats_space_history_upgrade_body_v3),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(modifier = Modifier.padding(top = 4.dp)) {
                Button(onClick = onUpgradeClick) {
                    Text(stringResource(CommonR.string.general_upgrade_action))
                }
            }
        }
    }
}

private val SpaceHistoryViewModel.Range.labelRes: Int
    get() = when (this) {
        SpaceHistoryViewModel.Range.DAYS_7 -> R.string.stats_space_history_range_7d
        SpaceHistoryViewModel.Range.DAYS_30 -> R.string.stats_space_history_range_30d
        SpaceHistoryViewModel.Range.DAYS_90 -> R.string.stats_space_history_range_90d
        SpaceHistoryViewModel.Range.DAYS_180 -> R.string.stats_space_history_range_180d
        SpaceHistoryViewModel.Range.DAYS_365 -> R.string.stats_space_history_range_365d
    }

@Preview2
@Composable
private fun SpaceHistoryScreenFreePreview() {
    PreviewWrapper {
        SpaceHistoryScreen(
            stateSource = MutableStateFlow(
                SpaceHistoryViewModel.State(
                    isPro = false,
                    showUpgradePrompt = true,
                    selectedRange = SpaceHistoryViewModel.Range.DAYS_7,
                ),
            ),
        )
    }
}

@Preview2
@Composable
private fun SpaceHistoryScreenProPreview() {
    PreviewWrapper {
        SpaceHistoryScreen(
            stateSource = MutableStateFlow(
                SpaceHistoryViewModel.State(
                    isPro = true,
                    showUpgradePrompt = false,
                    selectedRange = SpaceHistoryViewModel.Range.DAYS_30,
                    currentUsed = 44_000_000_000L,
                    currentFree = 20_000_000_000L,
                    minUsed = 40_000_000_000L,
                    maxUsed = 45_000_000_000L,
                    deltaUsed = 1_200_000_000L,
                ),
            ),
        )
    }
}
