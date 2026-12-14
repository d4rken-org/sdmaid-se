package eu.darken.sdmse.common.device

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
import dagger.Reusable
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.darken.sdmse.common.BuildWrap
import eu.darken.sdmse.common.debug.logging.Logging.Priority.VERBOSE
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.hasApiLevel
import eu.darken.sdmse.common.isInstalled
import javax.inject.Inject

@Suppress("SameParameterValue")
@Reusable
class DeviceDetective @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    init {
        log(TAG, VERBOSE) { "Loaded." }
    }

    /**
     * Leanback/TV-style device (Android TV, Google TV, TV boxes). UI policy checks (e.g. D-pad
     * focus handling) should use this instead of [getROMType]: ROM detection deliberately maps
     * some TV boxes back to [RomType.AOSP] even though they present a TV UI.
     */
    fun isTvLikeDevice(): Boolean {
        val uiManager = context.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        if (uiManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true

        val pm = context.packageManager
        @Suppress("DEPRECATION")
        if (pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION)) return true
        return pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    }

    /**
     * Does this device run a MediaTek SoC?
     *
     * The signals are a hierarchy, not an OR. [BuildWrap.SOC_MANUFACTURER] is authoritative when
     * present, because the weaker signals below would otherwise let an odd board name override a
     * device that has already told us it is Qualcomm. Matching is case-insensitive and never by
     * equality: affected devices ship "Mediatek" as well as "MediaTek", so an exact-match check
     * would miss exactly the hardware this exists for.
     */
    fun isMediatekSoc(): Boolean {
        BuildWrap.SOC_MANUFACTURER?.lowercase()?.let { socVendor ->
            return socVendor.contains("mediatek") || socVendor == "mtk"
        }
        // No vendor, but a model: MediaTek parts are "MT<number>", e.g. "MT8781V/NA".
        BuildWrap.SOC_MODEL?.lowercase()?.let { socModel ->
            return socModel.startsWith("mt")
        }
        // API<31 only, where neither SoC property exists. On MediaTek this is the chipset
        // ("mt6789"), but other vendors put a device codename here, so a codename that happens to
        // start with "mt" is a false positive. Acceptable: this only ever refines the wording of a
        // hint that is already gated on an observed connection failure.
        return BuildWrap.HARDWARE?.lowercase()?.startsWith("mt") == true
    }

    private fun manufactor(name: String): Boolean {
        return BuildWrap.MANUFACTOR.equals(name, ignoreCase = true)
    }

    private fun brand(name: String): Boolean {
        return BuildWrap.BRAND.equals(name, ignoreCase = true)
    }

    private fun display(name: String): Boolean {
        return BuildWrap.DISPLAY?.lowercase()?.contains(name.lowercase()) == true
    }

    private fun product(name: String): Boolean {
        return BuildWrap.PRODUCT?.lowercase()?.contains(name.lowercase()) == true
    }

    private fun apps(pkgs: Set<String>) = pkgs.any { context.isInstalled(it) }

    private fun versionStarts(prints: Set<String>) = prints.any {
        BuildWrap.VERSION.INCREMENTAL.startsWith(it)
    }

    private fun versionMatches(regex: Regex) = regex.containsMatchIn(BuildWrap.VERSION.INCREMENTAL)

    private val appDetailsSettingsPkg: String? by lazy {
        try {
            context.resolveAppDetailsSettingsPkg().also { log(TAG) { "App details settings package: $it" } }
        } catch (e: Exception) {
            log(TAG, WARN) { "Failed to resolve app details settings: ${e.asLog()}" }
            null
        }
    }

    fun getROMType(): RomType = when {
        isTvLikeDevice() -> when {
            // Older UGOOS firmware uses phone-style settings, newer firmware the Android TV settings app
            manufactor("UGOOS") && appDetailsSettingsPkg != ANDROID_TV_SETTINGS_PKG -> RomType.AOSP
            else -> RomType.ANDROID_TV
        }

        display("lineage") || product("lineage") || apps(LINEAGE_PKGS) -> RomType.LINEAGE
        // run mostly near-stock Android
        brand("alcatel") -> RomType.ALCATEL
        // Oppo uses ColorOS globally
        manufactor("oppo") && apps(COLOROS_PKGS) -> RomType.COLOROS
        // Flyme OS
        manufactor("meizu") && apps(FLYME_PKGS) -> RomType.FLYMEOS
        // EMUI (global), HarmonyOS (China)
        manufactor("huawei") && apps(MIUI_PKGS) -> RomType.HUAWEI
        // LG UX, last devices run Android, close to AOSP
        manufactor("lge") -> RomType.LGUX

        // Black Shark is a Xiaomi sub-brand running JoyUI (MIUI fork)
        manufactor("Xiaomi") || manufactor("POCO") || manufactor("blackshark") -> when {
            versionStarts(HYPEROS_VERSION_STARTS) || versionMatches(HYPEROS_VERSION_REGEX) -> when {
                // HyperOS 1.0 is based on Android 14 / API34, some backports exist (e.g. pissarropro)
                hasApiLevel(33) -> RomType.HYPEROS
                // Otherwise it is likely a false positive MIUI detection
                else -> RomType.MIUI
            }

            apps(MIUI_PKGS) && versionStarts(MIUI_VERSION_STARTS) -> RomType.MIUI
            else -> null
        }

        manufactor("nubia") -> RomType.NUBIA
        // Should be OxygenOS on earlier versions, and later based on ColorOS
        manufactor("OnePlus") -> RomType.OXYGENOS
        // runs Realme UI, which is a fork of ColorOS with minor changes.
        manufactor("realme") -> RomType.REALMEUI
        // One UI
        manufactor("samsung") -> RomType.ONEUI
        // Vivo is either Funtouch OS (global), which is AOSP like, or OriginOS (China), more modified
        manufactor("vivo") -> when {
            // FUNTOUCH: vivo/V2413_EEA/V2413:15/AP3A.240905.015.A2_V000L1/compiler03201816:user/release-keys
            !hasApiLevel(30) // First origin version was with API30/Android11
                    || apps(FUNTOUCH_PKGS)
                    || product("EEA") -> RomType.FUNTOUCHOS

            // ORIGIN: vivo/PD2366/PD2366:14/UP1A.231005.007_MOD1/compiler07161632:user/release-keys
            // ORIGIN: vivo/PD2454/PD2454:15/AP3A.240905.015.A2_V000L1/compiler250517195248:user/release-keys
            else -> RomType.ORIGINOS
        }
        // Earlier ROMs pre Android 12 run EMUI, Android 13+ is MagicOS
        manufactor("HONOR") -> RomType.HONOR
        // Minimal skin, some preinstalled apps and tweaks, overall, it's near-stock Android.
        manufactor("DOOGEE") -> RomType.DOOGEE
        // OUKITEL/OT5_EEA/OT5:13/TP1A.220624.014/20240528:user/release-keys
        // Stock ROM for the OUKITEL OT5 (European variant)
        manufactor("OUKITEL") -> RomType.OUKITEL
        else -> null
    } ?: RomType.AOSP

    companion object {

        private const val ANDROID_TV_SETTINGS_PKG = "com.android.tv.settings"
        private val MIUI_VERSION_STARTS = setOf(
            "V10",
            // xiaomi/cactus/cactus:9/PPR1.180610.011/V11.0.8.0.PCBMIXM:user/release-keys
            "V11",
            // Xiaomi/raphael_eea/raphael:10/QKQ1.190825.002/V12.0.1.0.QFKEUXM:user/release-keys
            "V12",
            // Xiaomi/venus_eea/venus:12/SKQ1.211006.001/V13.0.1.0.SKBEUXM:user/release-keys
            "V13",
            // Xiaomi/plato_id/plato:13/TP1A.220624.014/V14.0.1.0.TLQIDXM:user/release-keys
            "V14",
        )
        private val MIUI_PKGS = setOf(
            "com.miui.securitycenter"
        )

        val HYPEROS_VERSION_STARTS = setOf(
            // POCO/mondrian_global/mondrian:14/UKQ1.230804.001/V816.0.1.0.UMNMIXM:user/release-keys
            // Xiaomi/aristotle_eea/aristotle:14/UP1A.230905.011/V816.0.17.0.UMFEUXM:user/release-keys
            "V816.",
        )
        // OS1.0.12.0.ULLMIXM
        // Xiaomi/corot_global/corot:15/AP3A.240617.008/OS2.0.6.0.VMLMIXM:user/release-keys
        // POCO/miro_eea/miro:16/BP2A.250605.031.A3/OS3.0.3.0.WOMEUXM:user/release-keys
        // Xiaomi/nezha_eea/nezha:17/CP2A.260605.016/OS4.0.0.11.XPAEUXM:user/release-keys
        private val HYPEROS_VERSION_REGEX = Regex("^OS\\d")
        private val FLYME_PKGS = setOf(
            "com.meizu.flyme.update"
        )
        private val COLOROS_PKGS = setOf(
            // Not available on OPPO/CPH2247EEA/OP4F7FL1:11/RKQ1.201105.002/1632415665086:user/release-keys
            "com.coloros.simsettings",
            "com.coloros.filemanager"
        )
        private val LINEAGE_PKGS = setOf(
            "org.lineageos.lineagesettings",
            "lineageos.platform",
            "org.lineageos.settings.device",
        )
        private val FUNTOUCH_PKGS = setOf(
            "com.funtouch.uiengine"
        )
        private val TAG = logTag("DeviceDetective")
    }
}

internal fun Context.resolveAppDetailsSettingsPkg(): String? {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    return packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
}
