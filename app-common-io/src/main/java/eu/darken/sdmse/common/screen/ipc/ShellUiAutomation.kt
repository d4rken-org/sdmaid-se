package eu.darken.sdmse.common.screen.ipc

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.UiAutomation
import android.os.HandlerThread
import android.os.Looper
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.TimeoutException

/**
 * Registers a private UiAutomation for the duration of [use]. Only works in a shell-uid process.
 * Blocks the calling thread; the UiAutomation's own looper runs on a fresh [HandlerThread] that this code never blocks.
 */
internal object ShellUiAutomation {

    class UnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)

    /**
     * @throws UnavailableException if the UiAutomation could not be created or connected,
     * e.g. because another one is already registered system-wide.
     */
    fun <T> use(block: (UiAutomation) -> T): T {
        val looperThread = HandlerThread("ScreenOps-UiAutomation").apply { start() }
        var uiAutomation: UiAutomation? = null
        var connected = false
        try {
            val ua = try {
                create(looperThread.looper)
            } catch (e: Throwable) {
                throw UnavailableException("Failed to create UiAutomation", e.unwrap())
            }
            uiAutomation = ua
            try {
                connect(ua)
                connected = true
            } catch (e: Throwable) {
                throw UnavailableException("Failed to connect UiAutomation", e.unwrap())
            }

            val info = ua.serviceInfo
            if (info != null) {
                info.flags = info.flags or
                    AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                    AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                ua.serviceInfo = info
            }

            try {
                ua.waitForIdle(IDLE_TIMEOUT_MS, IDLE_GLOBAL_TIMEOUT_MS)
            } catch (_: TimeoutException) {
                // A busy screen is still readable
            }

            return block(ua)
        } finally {
            val ua = uiAutomation
            when {
                ua == null -> Unit
                connected -> try {
                    disconnect(ua)
                } catch (e: Throwable) {
                    log(TAG, WARN) { "Failed to disconnect UiAutomation: ${e.unwrap()}" }
                }

                else -> quitRemoteCallbackThread(ua)
            }
            looperThread.quitSafely()
        }
    }

    @SuppressLint("PrivateApi")
    private fun create(looper: Looper): UiAutomation {
        val connectionInterface = Class.forName("android.app.IUiAutomationConnection")
        val connection = Class.forName("android.app.UiAutomationConnection").getConstructor().newInstance()
        val constructor = UiAutomation::class.java.getDeclaredConstructor(Looper::class.java, connectionInterface)
        constructor.isAccessible = true
        return constructor.newInstance(looper, connection)
    }

    /**
     * Without [UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES] the framework unbinds every other
     * accessibility service, including our own.
     */
    @SuppressLint("DiscouragedPrivateApi")
    private fun connect(uiAutomation: UiAutomation) {
        val connect = UiAutomation::class.java.getDeclaredMethod("connect", Int::class.javaPrimitiveType)
        connect.isAccessible = true
        connect.invoke(uiAutomation, UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    }

    /**
     * Only valid after a successful connect: AOSP UiAutomation leaves a rejected connect in state CONNECTING,
     * and disconnect() then throws without quitting the internal callback thread.
     */
    @SuppressLint("DiscouragedPrivateApi")
    private fun disconnect(uiAutomation: UiAutomation) {
        val disconnect = UiAutomation::class.java.getDeclaredMethod("disconnect")
        disconnect.isAccessible = true
        disconnect.invoke(uiAutomation)
    }

    /** Best effort cleanup after a rejected connect, see [disconnect]. */
    @SuppressLint("DiscouragedPrivateApi")
    private fun quitRemoteCallbackThread(uiAutomation: UiAutomation) {
        try {
            val field = UiAutomation::class.java.getDeclaredField("mRemoteCallbackThread")
            field.isAccessible = true
            (field.get(uiAutomation) as? HandlerThread)?.quitSafely()
        } catch (e: Throwable) {
            log(TAG, WARN) { "Failed to quit UiAutomation callback thread: $e" }
        }
    }

    private fun Throwable.unwrap(): Throwable = if (this is InvocationTargetException) targetException ?: this else this

    private const val IDLE_TIMEOUT_MS = 100L
    private const val IDLE_GLOBAL_TIMEOUT_MS = 500L
    private val TAG = logTag("ScreenOps", "UiAutomation")
}
