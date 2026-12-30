# Code Style

## General Principles

- Package by feature, not by layer
- Prefer adding to existing files unless creating new logical components
- Write minimalistic and concise code
- Don't add code comments for obvious code
- Prefer flow-based solutions
- Prefer reactive programming
- Cancel-able operations should be implemented for good UX

## Kotlin Conventions

- Add trailing commas for multi-line parameter lists and collections
- When using `if` that is not single-line, always use brackets
- Use `FlowCombineExtensions` instead of nesting multiple combine statements
- Place `@Suppress` annotations as close as possible to the affected code (e.g., on a constructor or function, not the entire class)

## UI Patterns

- All screens are Compose — the legacy Fragment / XML-layout UI has been fully removed

### Host/Page Pattern (mandatory for all Compose screens)

Every screen splits into two composables:

**`<Feature>ScreenHost`** — ViewModel wiring + side effects. The only place that touches `hiltViewModel()`, collects one-shot events, launches activity results, and starts intents. Must call `ErrorEventHandler(vm)` and `NavigationEventHandler(vm)`.

**`<Feature>Screen`** — Pure presentation. Accepts `Flow<State>` or simple parameters. Previewable with mock `flowOf()` data. Marked `internal`.

```kotlin
@Composable
fun MyScreenHost(vm: MyViewModel = hiltViewModel()) {
    ErrorEventHandler(vm)
    NavigationEventHandler(vm)
    MyScreen(stateSource = vm.state, onAction = vm::doThing)
}

@Composable
internal fun MyScreen(
    stateSource: Flow<MyViewModel.State> = flowOf(MyViewModel.State()),
    onAction: () -> Unit = {},
) { ... }
```

### Compose Conventions

- `modifier: Modifier = Modifier` must be the **first parameter** in `@Composable` functions
- All composables must have `@Preview2` previews wrapped in `PreviewWrapper`
- Preview functions: `private`, named `ComponentNamePreview()`, placed below the composable
- Extract composables to separate files when the file exceeds ~200 lines
- Reusable composables (e.g., `SdmMascot`) belong in `app-common-ui/.../compose/`
- In `when` expressions, omit braces for single-expression branches; a composable's trailing lambda does not require wrapper braces

### Shared Compose Components

- **`SdmMascot`** (`app-common-ui/.../compose/SdmMascot.kt`): Lottie-based animated mascot with occasion costumes (a hat overlay plus a re-skinned cup layer). Modes: `SdmMascotMode.Animated` (default; dresses for the current `Occasions.Period` from `app-common/.../occasion/Occasions.kt`) and `Party` (New Year hat, plain cup). The dashboard slogan and loading lines follow the same occasion. `LocalMascotOccasion` pins one; `PreviewWrapper` pins `NONE`, so previews and screenshots never depend on the date
  - Debug builds read a forced occasion from a file, re-read whenever the app comes back to the foreground: `adb shell 'f=/sdcard/Android/data/eu.darken.sdmse/files/occasion-override; echo HALLOWEEN > $f && chmod 644 $f'`, then leave and return to the app (start the app once after installing, and keep the `chmod`: a file the shell creates there is unreadable for the app otherwise). Any `Occasions.Period` name works (case-insensitive), `NONE` forces no occasion. Clear with `adb shell rm /sdcard/Android/data/eu.darken.sdmse/files/occasion-override` and leave/return again
- **Settings toolkit** (`app-common-ui/.../compose/settings/`): `SettingsPreferenceItem`, `SettingsSwitchItem`, `SettingsBaseItem`
- **`Preview2`/`PreviewWrapper`** (`app-common-ui/.../compose/preview/`): Multi-preview annotation (light+dark) and themed wrapper

## Logging

Use `logTag()` to create tags and `log()` with lambda messages:

```kotlin
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.debug.logging.Logging.Priority.*

companion object {
    private val TAG = logTag("AppCleaner")
    // Multi-part: logTag("Review", "Settings", "Gplay") → "SDMSE:Review:Settings:Gplay"
}

log(TAG) { "Processing $item" }           // DEBUG (default)
log(TAG, INFO) { "Scan complete" }         // INFO
log(TAG, WARN) { "Unexpected state" }      // WARN
log(TAG, ERROR) { "Failed: ${e.asLog()}" } // ERROR with stacktrace
```

