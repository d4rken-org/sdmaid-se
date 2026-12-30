package eu.darken.sdmse.common.occasion

import android.content.Context
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import java.io.IOException

private val TAG = logTag("Occasion", "Override")

/** Reads an optional occasion override in debug builds. */
internal fun readOccasionOverride(context: Context): String? = try {
    context.getExternalFilesDir(null)?.resolve("occasion-override")?.takeIf { it.isFile }?.readText()
} catch (e: IOException) {
    log(TAG, WARN) { "Failed to read the occasion override: ${e.asLog()}" }
    null
} catch (e: SecurityException) {
    log(TAG, WARN) { "Failed to read the occasion override: ${e.asLog()}" }
    null
}
