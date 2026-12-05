package eu.darken.sdmse.analyzer.core.content

import android.content.Context
import eu.darken.sdmse.analyzer.R
import eu.darken.sdmse.common.ca.caString
import eu.darken.sdmse.common.ca.toCaString
import eu.darken.sdmse.common.error.HasLocalizedError
import eu.darken.sdmse.common.error.LocalizedError
import eu.darken.sdmse.common.error.localized
import eu.darken.sdmse.common.files.APath
import eu.darken.sdmse.common.files.WriteException
import eu.darken.sdmse.common.getQuantityString2
import eu.darken.sdmse.exclusion.ui.PathExclusionEditorRoute
import eu.darken.sdmse.exclusion.ui.editor.path.PathExclusionEditorOptions

/**
 * Some content targets could not be deleted. [failedPaths] is in failure order, [cause] is the first failure.
 */
class ContentDeleteException(
    val failedPaths: Set<APath>,
    val deletedCount: Int,
    override val cause: Throwable,
) : Exception(
    "Failed to delete ${failedPaths.size} item(s), deleted $deletedCount: $failedPaths",
    cause,
), HasLocalizedError {

    override fun getLocalizedError(): LocalizedError {
        val singleFailure = failedPaths.singleOrNull()
        return LocalizedError(
            throwable = this,
            label = R.string.analyzer_content_delete_incomplete_title.toCaString(),
            description = caString { cx ->
                listOfNotNull(
                    summary(cx),
                    pathList(cx),
                    reason(cx),
                ).joinToString("\n\n")
            },
            infoActionLabel = singleFailure?.let {
                eu.darken.sdmse.common.exclusion.R.string.exclusion_create_action.toCaString()
            },
            infoActionRoute = singleFailure?.let {
                PathExclusionEditorRoute(initial = PathExclusionEditorOptions(targetPath = it))
            },
        )
    }

    private fun summary(cx: Context): String {
        val failedText = cx.getQuantityString2(R.plurals.analyzer_content_delete_failed_x_items, failedPaths.size)
        if (deletedCount <= 0) return failedText
        val deletedText = cx.getQuantityString2(
            eu.darken.sdmse.common.R.plurals.general_delete_success_deleted_x,
            deletedCount,
        )
        return "$deletedText $failedText"
    }

    private fun pathList(cx: Context): String {
        val lines = failedPaths.take(MAX_LISTED_PATHS).map { it.userReadablePath.get(cx) }.toMutableList()
        val remaining = failedPaths.size - MAX_LISTED_PATHS
        if (remaining > 0) {
            lines.add(cx.getQuantityString2(R.plurals.analyzer_content_delete_failed_more_x, remaining))
        }
        return lines.joinToString("\n")
    }

    private fun reason(cx: Context): String? {
        // WriteException(WriteException(IOException("ADB delete() call returned false"))) -> the IOException
        var current: Throwable = cause
        while (current is WriteException && current.cause != null) {
            current = current.cause!!
        }
        // A cause-less WriteException's description would only repeat "Can't access <path>".
        if (current is WriteException) return null

        val text = current.localized(cx).description.get(cx).takeIf { it.isNotBlank() } ?: return null
        return if (failedPaths.size == 1) {
            text
        } else {
            cx.getString(R.string.analyzer_content_delete_failed_first_reason, text)
        }
    }

    companion object {
        private const val MAX_LISTED_PATHS = 5
    }
}
