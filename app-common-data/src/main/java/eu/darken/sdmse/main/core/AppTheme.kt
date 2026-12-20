package eu.darken.sdmse.main.core

import eu.darken.sdmse.common.coroutine.AppScope
import eu.darken.sdmse.common.theming.ThemeState
import eu.darken.sdmse.common.upgrade.UpgradeRepo
import eu.darken.sdmse.common.debug.logging.Logging.Priority.ERROR
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The theme the app shows. Theme settings need Pro, so without it the defaults apply; the stored
 * choices stay untouched for when Pro comes back.
 */
@Singleton
class AppTheme @Inject constructor(
    @AppScope appScope: CoroutineScope,
    generalSettings: GeneralSettings,
    upgradeRepo: UpgradeRepo,
) {
    val state: StateFlow<ThemeState> = combine(
        generalSettings.themeState.catch { e ->
            // Same values themeStateBlocking guards: @AppScope has no handler, a throw here ends the process.
            if (e is CancellationException) throw e
            log(TAG, ERROR) { "Failed to read theme, using defaults: ${e.asLog()}" }
            emit(ThemeState())
        },
        upgradeRepo.upgradeInfo.map { it.isPro }.distinctUntilChanged(),
    ) { stored, isPro -> effectiveTheme(stored, isPro) }
        .stateIn(
            appScope,
            SharingStarted.Eagerly,
            // The first activity is themed from this before any flow runs. The first answer is a local
            // read (FOSS cache, Play grace cache), so wait for it briefly rather than guess either way.
            effectiveTheme(
                generalSettings.themeStateBlocking,
                runBlocking { withTimeoutOrNull(FIRST_ANSWER_MS) { upgradeRepo.upgradeInfo.first().isPro } } ?: false,
            ),
        )

    /** For callers that can't suspend. */
    val current: ThemeState
        get() = state.value

    private companion object {
        const val FIRST_ANSWER_MS = 500L
        val TAG = logTag("Theme", "App")
    }
}

fun effectiveTheme(stored: ThemeState, isPro: Boolean): ThemeState =
    if (isPro) stored else ThemeState()
