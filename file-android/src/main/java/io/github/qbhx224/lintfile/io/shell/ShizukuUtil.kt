// Modified from io.github.lumkit.io (LintFile, LGPL v2.1), original author: lumkit.
// Modified by qbhx224 on 2026-08-05. See README.md and NOTICE.
package io.github.qbhx224.lintfile.io.shell

import roro.stellar.Stellar


object ShizukuUtil {

    const val REQUEST_CODE = 0x000001

    val onRequestPermissionResultListener by lazy {
        Stellar.OnRequestPermissionResultListener { _, _, _ ->
            checkPermission()
        }
    }

    fun addListener(onRequestPermissionResultListener: Stellar.OnRequestPermissionResultListener) {
        Stellar.addRequestPermissionResultListener(onRequestPermissionResultListener)
    }

    fun removeListener(onRequestPermissionResultListener: Stellar.OnRequestPermissionResultListener) {
        Stellar.removeRequestPermissionResultListener(onRequestPermissionResultListener)
    }

    fun checkPermission(): Boolean = try {
        Stellar.checkSelfPermission()
    } catch (e: Exception) {
        e.printStackTrace()
        false
    }

    fun isShizukuAvailable(): Boolean = try {
        Stellar.pingBinder() && checkPermission()
    } catch (e: Exception) {
        false
    }

    fun runCmd(cmd: String): String? = try {
        AdbShellPublic.doCmdSync(cmd)
    } catch (e: ShellException) {
        e.printStackTrace()
        null
    }

    fun requestPermission() {
        Stellar.requestPermission(requestCode = REQUEST_CODE)
    }
}
