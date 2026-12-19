package eu.darken.sdmse.common.upgrade.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.darken.sdmse.common.datastore.createValue
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.fossCacheDataStore by preferencesDataStore(name = "settings_foss")

@Singleton
class FossCache internal constructor(
    // Test seam: the store is handed in so a test can supply its own DataStore instead of the
    // Context-bound production delegate. Same pattern as BillingCache.
    private val dataStore: DataStore<Preferences>,
    json: Json,
) {

    @Inject constructor(
        @ApplicationContext context: Context,
        json: Json,
    ) : this(context.fossCacheDataStore, json)

    val upgrade = dataStore.createValue<FossUpgrade?>(
        key = UPGRADE_KEY,
        json = json,
        defaultValue = null,
    )

    /** Whether an unlock record is stored at all, even one that no longer decodes. */
    suspend fun hasUpgradeRecord(): Boolean = dataStore.data.first().asMap().keys.any { it.name == UPGRADE_KEY }

    private companion object {
        const val UPGRADE_KEY = "foss.upgrade"
    }
}
