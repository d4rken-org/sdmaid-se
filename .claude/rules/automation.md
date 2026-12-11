---
paths:
  - "app-common-automation/**"
  - "**/automation/**"
  - "**/*Automation*.kt"
---

# Automation System

SD Maid SE uses an accessibility service for automation features (AppCleaner automation).

## Core Components

- `AutomationManager`: Handles accessibility service lifecycle and permissions
- `AutomationService`: Extends AccessibilityService for UI automation

## Common Automation Errors

- `AutomationNoConsentException`: User hasn't consented to automation
- `AutomationNotEnabledException`: Accessibility service not enabled
- `AutomationNotRunningException`: Service enabled but not running

## Implementation Patterns

- Automation tasks are built using a stepper pattern for complex UI interactions
- Supports different automation specs per app and Android version
- Debug recorder available for capturing automation sessions

## AppCleaner: where automation actually runs

The scan path contains no automation at all. `AppCleaner.performScan` never touches the accessibility
path. ACS work happens in `performProcessing`, gated on `AppCleanerProcessingTask.includeInaccessible`,
which builds the `ClearCacheTask` via `InaccessibleDeleter`. Within AppCleaner,
`AutomationCompatibilityException` ("Automation compatibility") is thrown only by `ClearCacheModule`, once
`AUTOMATION_FAILURE_LIMIT` targets have failed with an unusable-automation error and nothing has succeeded.
AppControl throws it too, when force-stop, archive or restore give up.

When the dialog also shows the ADB access sentence and a Setup button, neither root nor ADB was usable at
the give-up. In AppCleaner this only happens on a whole-tool clean, not a delete of selected apps.

Consequences:

- A debug log recorded while only scanning contains no automation activity. Reproducing an automation
  error requires running the actual clean/delete step.
- With the accessibility service off, the same path raises "Service isn't enabled" instead, so a report
  naming the compatibility error implies the service was on.

## Debugging: the service sees a different tree

A `uiautomator dump` is not evidence about what `AutomationService` sees. It shows nodes the app's own
service cannot reach: clear-cache buttons that are marked `NAF="true"`, or that carry a
`content-desc` and are clickable in the dump, while `findClearCacheCandidate` still returns null. The
DPAD fallback exists because the service gets a different tree.

On Android 17 the cause is SettingsLib's expressive action-button row
(`layout-v36/settingslib_expressive_action_buttons.xml`, AOSP `android17-release`): its root sets
`filterTouchesWhenObscured`, which makes the row `accessibilityDataSensitive`, and the framework hides such
views from services without `isAccessibilityTool`. `UiAutomation` declares that flag by default, so the
dump sees what the service can't. DPAD key focus doesn't go through that filter.

With ADB (Shizuku) available, the AOSP and One UI Clear cache steps look for a button the service
doesn't get in a shell UiAutomation snapshot (`ShellTree`) and count a shell click only once the target's
cache bytes drop, before falling back to the existing paths (DPAD on AOSP).

To learn what the service sees, capture the app's own ACS-DEBUG dump with debug recording enabled
during a run. Use uiautomator only for questions about platform behaviour, such as where DPAD focus
lands, and never while a run is in progress (see below).

The framework often reports no focus change after a DPAD action. A focus read-back that still shows the
starting node proves nothing; only a reading that differs from it carries information.

## Reproducing on a device

- With root usable, `AppScanner` skips inaccessible-cache detection, so the accessibility path never
  runs. Deny root to the app first.
- When SD Maid holds `WRITE_SECURE_SETTINGS` (granted via adb, Shizuku or root), `AutomationManager`
  switches the service off after every run (`serviceLauncher: canToggle=true`, then
  `writeServicesDirect([])`). That is intended. Dev devices usually hold the permission, plain users
  don't: check `canToggle=` in a reporter's log before calling a teardown a bug, and match a plain user
  with `pm revoke eu.darken.sdmse android.permission.WRITE_SECURE_SETTINGS`.
- Any `UiAutomation` connection makes the framework unbind other accessibility services, about 330 ms
  later. A `uiautomator dump`, and every UI tool built on one, kills a run mid-way with
  `onUnbind(mCallingUid=1000)`, which is the symptom most reports describe. Drive the run with
  `adb shell input tap/keyevent`, read the screen with `adb exec-out screencap -p`, read state with
  `settings get secure enabled_accessibility_services`, and confirm the run's logcat has no
  `uiautomator` lines.
