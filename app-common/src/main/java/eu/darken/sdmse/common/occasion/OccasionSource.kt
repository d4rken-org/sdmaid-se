package eu.darken.sdmse.common.occasion

import android.content.Context
import androidx.annotation.VisibleForTesting
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * The occasion everything seasonal reads unless `LocalMascotOccasion` pins one: the debug override file if set,
 * else the calendar. Holds its last answer; composition roots call [refresh] on first composition and on resume.
 */
object OccasionSource {

    private val TAG = logTag("Occasion", "Source")

    private val mutex = Mutex()
    private val _state = MutableStateFlow(Occasions.current(LocalDate.now()))
    val state: StateFlow<Occasions.Period> = _state.asStateFlow()

    suspend fun refresh(context: Context) = refresh(
        readOverride = { readOccasionOverride(context) },
        today = { LocalDate.now() },
    )

    @VisibleForTesting
    suspend fun refresh(readOverride: () -> String?, today: () -> LocalDate) = mutex.withLock {
        val override = withContext(Dispatchers.IO) { Occasions.parseOverride(readOverride()) }
        val next = Occasions.resolve(pinned = null, override = override, today = today())
        if (next != _state.value) log(TAG) { "Occasion changed to $next (override=$override)" }
        _state.value = next
    }
}
