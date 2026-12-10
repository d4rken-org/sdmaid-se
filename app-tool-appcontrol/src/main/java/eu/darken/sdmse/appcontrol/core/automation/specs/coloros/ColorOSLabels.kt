package eu.darken.sdmse.appcontrol.core.automation.specs.coloros

import dagger.Reusable
import eu.darken.sdmse.appcontrol.core.automation.specs.AppControlLabelSource
import eu.darken.sdmse.automation.core.specs.AutomationExplorer
import eu.darken.sdmse.common.pkgs.toPkgId
import javax.inject.Inject

@Reusable
class ColorOSLabels @Inject constructor() : AppControlLabelSource {

    // The force-stop confirmation dialog's positive button. Not always the same text as AOSP's
    // `force_stop` on the App info screen, e.g. OxygenOS 16 (CPH2621) de: "Stoppen" vs "Anhalten erzwingen".
    fun getForceStopDialogConfirmDynamic(
        acsContext: AutomationExplorer.Context,
    ): Set<String> = acsContext.getStrings(SETTINGS_PKG, setOf("oplus_force_stop"))

    companion object {
        val SETTINGS_PKG = "com.android.settings".toPkgId()
    }
}
