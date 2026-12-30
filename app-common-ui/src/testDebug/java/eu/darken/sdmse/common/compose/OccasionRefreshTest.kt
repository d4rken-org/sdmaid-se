package eu.darken.sdmse.common.compose

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import eu.darken.sdmse.common.occasion.OccasionSource
import eu.darken.sdmse.common.occasion.Occasions.Period
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import testhelpers.compose.BaseComposeRobolectricTest
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReference

class OccasionRefreshTest : BaseComposeRobolectricTest() {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val file get() = context.getExternalFilesDir(null)!!.resolve("occasion-override")
    private val plainDay = LocalDate.of(2026, 6, 10)

    private class TestOwner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.STARTED }
        override val lifecycle: Lifecycle get() = registry
    }

    @Before
    fun seed() = runBlocking { OccasionSource.refresh(readOverride = { "NONE" }, today = { plainDay }) }

    @After
    fun cleanup() {
        file.delete()
        runBlocking { OccasionSource.refresh(readOverride = { null }, today = { plainDay }) }
    }

    @Test
    fun `first composition and resume each re-read the override file`() {
        val owner = TestOwner()
        val seen = AtomicReference<Period?>()
        file.writeText("XMAS")

        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                OccasionRefresh()
                val occasion = currentOccasion()
                SideEffect { seen.set(occasion) }
            }
        }
        // The owner is only STARTED, so this can only come from the first-composition refresh.
        composeRule.waitUntil(5_000) { seen.get() == Period.XMAS }

        file.writeText("OKTOBERFEST")
        composeRule.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        composeRule.waitUntil(5_000) { seen.get() == Period.OKTOBERFEST }
    }
}
