package eu.darken.sdmse.appcleaner.core.automation

import eu.darken.sdmse.common.pkgs.features.InstallId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The apps whose "Clear cache" press a spec verified in this clean, by a drop of the cache bytes or of Settings'
 * Cache row, before it reported the press as a success. [startClean] begins a new clean.
 */
@Singleton
class ClearCacheVerifications @Inject constructor() {

    private val verified = mutableSetOf<InstallId>()

    @Synchronized
    fun startClean() {
        verified.clear()
    }

    @Synchronized
    fun markVerified(id: InstallId) {
        verified.add(id)
    }

    /** Those of [ids] that were verified, e.g. the clean's successes: a verified press can still end in a failure. */
    @Synchronized
    fun verifiedAmong(ids: Collection<InstallId>): Set<InstallId> = ids.filterTo(mutableSetOf()) { it in verified }
}
