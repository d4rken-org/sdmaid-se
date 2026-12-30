package eu.darken.sdmse.common.compose

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import eu.darken.sdmse.common.LoadingEggText
import eu.darken.sdmse.common.ca.CaString
import eu.darken.sdmse.common.easterEggProgressMsg
import eu.darken.sdmse.common.occasion.OccasionSource
import eu.darken.sdmse.common.occasion.Occasions
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Pins the occasion the mascot and the seasonal texts follow. Null follows [OccasionSource]; `PreviewWrapper` pins
 * [Occasions.Period.NONE] so previews and screenshots don't depend on the day they are rendered.
 */
val LocalMascotOccasion: ProvidableCompositionLocal<Occasions.Period?> = staticCompositionLocalOf { null }

@Composable
fun currentOccasion(): Occasions.Period {
    val live by OccasionSource.state.collectAsState()
    return LocalMascotOccasion.current ?: live
}

/** Place once per composition root that shows seasonal content: re-reads the occasion on first composition and resume. */
@Composable
fun OccasionRefresh() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { OccasionSource.refresh(context) }
    LifecycleResumeEffect(Unit) {
        scope.launch { OccasionSource.refresh(context) }
        onPauseOrDispose { }
    }
}

/** A loading line for the current occasion, kept until the occasion changes. */
@StringRes
@Composable
fun rememberLoadingEgg(): Int {
    val occasion = currentOccasion()
    return remember(occasion) { easterEggProgressMsg(occasion, Random) }
}

/** [asComposable] for progress texts: resolves [LoadingEggText] with [rememberLoadingEgg]. */
@Composable
fun CaString.asProgressText(): String = if (this === LoadingEggText) {
    stringResource(rememberLoadingEgg())
} else {
    asComposable()
}
