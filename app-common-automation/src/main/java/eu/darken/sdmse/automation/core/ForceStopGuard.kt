package eu.darken.sdmse.automation.core

import android.content.ComponentName
import android.provider.Settings
import dagger.Reusable
import eu.darken.sdmse.common.SystemSettingsProvider
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.pkgs.Pkg
import eu.darken.sdmse.common.pkgs.toPkgId
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/**
 * Android turns off the accessibility services and accessibility shortcut targets of a package
 * that is force-stopped, and resets the default keyboard when its package is force-stopped.
 */
@Reusable
class ForceStopGuard @Inject constructor(
    private val settingsProvider: SystemSettingsProvider,
) {

    /**
     * Packages that must not be force-stopped in bulk, or `null` if they could not be determined.
     */
    suspend fun protectedPkgs(): Set<Pkg.Id>? = resolveProtectedPkgs { key ->
        settingsProvider.get<String>(SystemSettingsProvider.Type.SECURE, key)
    }

    companion object {
        private val TAG = logTag("Automation", "ForceStopGuard")

        internal const val KEY_SHORTCUT_TARGET = "accessibility_shortcut_target_service"
        internal const val KEY_BUTTON_TARGETS = "accessibility_button_targets"

        internal suspend fun resolveProtectedPkgs(read: suspend (String) -> String?): Set<Pkg.Id>? {
            suspend fun readCatching(key: String): Result<String?> = try {
                Result.success(read(key))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                log(TAG, WARN) { "Failed to read $key: ${e.asLog()}" }
                Result.failure(e)
            }

            val enabledServices = readCatching(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .getOrElse { return null }
            val defaultIme = readCatching(Settings.Secure.DEFAULT_INPUT_METHOD)
                .getOrElse { return null }
            val shortcutTarget = readCatching(KEY_SHORTCUT_TARGET).getOrNull()
            val buttonTargets = readCatching(KEY_BUTTON_TARGETS).getOrNull()

            val components = AutomationManager.parseAccessibilityTargets(
                enabledServices,
                shortcutTarget,
                buttonTargets,
            )
            val imeComponent = defaultIme?.takeIf { it.isNotBlank() }?.let { ComponentName.unflattenFromString(it) }

            return (components + listOfNotNull(imeComponent))
                .map { it.packageName.toPkgId() }
                .toSet()
                .also { log(TAG) { "Protected packages: $it" } }
        }
    }
}
