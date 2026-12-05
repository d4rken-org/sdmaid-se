package eu.darken.sdmse.stats.ui.spacehistory

import android.text.format.DateFormat
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.PopupWindow
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.findViewTreeCompositionContext
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import eu.darken.sdmse.common.ByteFormatter
import eu.darken.sdmse.common.stats.R
import eu.darken.sdmse.common.theming.SdmSeTheme
import eu.darken.sdmse.stats.core.db.ReportEntity
import eu.darken.sdmse.stats.core.db.SpaceSnapshotEntity
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object SpaceHistoryMarkerTooltip {

    private val timeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

    fun show(chart: SpaceHistoryChartView, report: ReportEntity, screenX: Int, screenY: Int): PopupWindow {
        val context = chart.context

        val time = report.endAt.atZone(ZoneId.systemDefault()).format(timeFormatter)
        val affectedSpace = report.affectedSpace
        val detailText = if (affectedSpace != null && affectedSpace > 0) {
            val freed = ByteFormatter.formatSize(context, affectedSpace).first
            "${context.getString(R.string.stats_space_history_marker_freed, freed)} · $time"
        } else {
            time
        }

        return showPopup(chart, screenX, screenY, onDismiss = { chart.clearSelection() }) {
            SpaceHistoryTooltipContent(tool = report.tool, detailText = detailText)
        }
    }

    fun showReading(
        chart: SpaceHistoryChartView,
        snapshot: SpaceSnapshotEntity,
        screenX: Int,
        screenY: Int,
    ): PopupWindow {
        val context = chart.context
        val zone = ZoneId.systemDefault()
        val recordedAt = snapshot.recordedAt.atZone(zone)
        val skeleton = SpaceHistoryChartMath.readingSkeleton(
            date = recordedAt.toLocalDate(),
            today = LocalDate.now(zone),
            is24Hour = DateFormat.is24HourFormat(context),
        )
        val locale = Locale.getDefault()
        val formatter = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

        val dateText = recordedAt.format(formatter)
        val usedText = context.getString(
            R.string.stats_space_history_reading_used,
            ByteFormatter.formatSize(context, snapshot.spaceCapacity - snapshot.spaceFree).first,
        )
        val freeText = context.getString(
            R.string.stats_space_history_reading_free,
            ByteFormatter.formatSize(context, snapshot.spaceFree).first,
        )

        return showPopup(chart, screenX, screenY, onDismiss = { chart.clearReadingSelection() }) {
            SpaceHistoryReadingTooltipContent(dateText = dateText, usedText = usedText, freeText = freeText)
        }
    }

    private fun showPopup(
        chart: SpaceHistoryChartView,
        screenX: Int,
        screenY: Int,
        onDismiss: () -> Unit,
        content: @Composable () -> Unit,
    ): PopupWindow {
        val context = chart.context

        val composeView = ComposeView(context).apply {
            chart.findViewTreeLifecycleOwner()?.let(::setViewTreeLifecycleOwner)
            chart.findViewTreeViewModelStoreOwner()?.let(::setViewTreeViewModelStoreOwner)
            chart.findViewTreeSavedStateRegistryOwner()?.let(::setViewTreeSavedStateRegistryOwner)
            chart.findViewTreeCompositionContext()?.let(::setParentCompositionContext)
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent {
                SdmSeTheme {
                    content()
                }
            }
        }

        val popup = PopupWindow(
            composeView,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            isOutsideTouchable = true
            elevation = 8f
            setOnDismissListener { onDismiss() }
        }

        val margin = (12 * context.resources.displayMetrics.density).toInt()

        composeView.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val w = composeView.measuredWidth
                val h = composeView.measuredHeight
                if (w == 0 || h == 0) return true
                composeView.viewTreeObserver.removeOnPreDrawListener(this)
                popup.update(screenX - w / 2, screenY - h - margin, w, h)
                // Listener already removed above — return true so this draw pass isn't dropped
                // (returning false would cancel the frame and cause a visible jank artifact).
                return true
            }
        })

        popup.showAtLocation(chart, Gravity.NO_GRAVITY, screenX, screenY)
        return popup
    }
}
