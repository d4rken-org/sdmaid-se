package eu.darken.sdmse.common.adb.service

import android.content.Context
import androidx.annotation.Keep
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import eu.darken.flowshell.core.cmd.FlowCmd
import eu.darken.flowshell.core.cmd.execute
import eu.darken.sdmse.common.adb.AdbServiceConnection
import eu.darken.sdmse.common.debug.logging.Logging.Priority.INFO
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.files.local.ipc.FileOpsConnection
import eu.darken.sdmse.common.files.local.ipc.FileOpsHost
import eu.darken.sdmse.common.pkgs.pkgops.ipc.PkgOpsConnection
import eu.darken.sdmse.common.pkgs.pkgops.ipc.PkgOpsHost
import eu.darken.sdmse.common.screen.ipc.ScreenOpsConnection
import eu.darken.sdmse.common.screen.ipc.ScreenOpsHost
import eu.darken.sdmse.common.shell.ipc.ShellOpsConnection
import eu.darken.sdmse.common.shell.ipc.ShellOpsHost
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@Keep
class AdbServiceHost @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileOpsHost: Lazy<FileOpsHost>,
    private val pkgOpsHost: Lazy<PkgOpsHost>,
    private val shellOpsHost: Lazy<ShellOpsHost>,
    private val screenOpsHost: Lazy<ScreenOpsHost>,
) : AdbServiceConnection.Stub() {

    init {
        log(TAG, INFO) { "init()" }
    }

    override fun checkBase(): String {
        val sb = StringBuilder()
        sb.append("Our pkg: ${context.packageName}\n")
        val ids = runBlocking { FlowCmd("id").execute() }
        sb.append("Shell ids are: ${ids.merged}\n")
        val result = sb.toString()
        log(TAG) { "checkBase(): $result" }
        return result
    }

    override fun getFileOps(): FileOpsConnection = fileOpsHost.get()

    override fun getPkgOps(): PkgOpsConnection = pkgOpsHost.get()

    override fun getShellOps(): ShellOpsConnection = shellOpsHost.get()

    override fun getScreenOps(): ScreenOpsConnection = screenOpsHost.get()

    companion object {
        private val TAG = logTag("ADB", "Service", "Host")
    }
}