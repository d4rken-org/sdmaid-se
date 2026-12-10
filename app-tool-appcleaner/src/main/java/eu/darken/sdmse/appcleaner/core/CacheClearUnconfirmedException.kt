package eu.darken.sdmse.appcleaner.core

import eu.darken.sdmse.appcleaner.R
import eu.darken.sdmse.common.ca.toCaString
import eu.darken.sdmse.common.error.HasLocalizedError
import eu.darken.sdmse.common.error.LocalizedError

/**
 * The automation pressed "Clear cache", but the cache size Android reports afterwards never went
 * below what it was before. Not permanent: the app stays actionable and a later run may succeed.
 */
class CacheClearUnconfirmedException(
    message: String,
) : Exception(message), HasLocalizedError {
    override fun getLocalizedError() = LocalizedError(
        throwable = this,
        label = R.string.appcleaner_automation_error_clear_unconfirmed_title.toCaString(),
        description = R.string.appcleaner_automation_error_clear_unconfirmed_body.toCaString(),
    )
}
