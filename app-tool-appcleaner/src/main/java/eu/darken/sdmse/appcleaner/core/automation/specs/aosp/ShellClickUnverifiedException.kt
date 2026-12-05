package eu.darken.sdmse.appcleaner.core.automation.specs.aosp

/** Ends the step attempt after a delivered shell click that didn't verify, so DPAD runs in a fresh attempt. */
internal class ShellClickUnverifiedException(message: String) : Exception(message)
