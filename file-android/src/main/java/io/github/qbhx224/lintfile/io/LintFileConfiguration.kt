// Modified from io.github.lumkit.io (LintFile, LGPL v2.1), original author: lumkit.
// Modified by qbhx224 on 2026-08-05. See README.md and NOTICE.
package io.github.qbhx224.lintfile.io

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import io.github.qbhx224.lintfile.io.data.IoModel
import io.github.qbhx224.lintfile.io.data.LintFileConfig
import io.github.qbhx224.lintfile.io.shell.ShizukuUtil

class LintFileConfiguration {

    companion object {
        @SuppressLint("StaticFieldLeak")
        val instance = LintFileConfiguration()
    }

    internal lateinit var context: Context
    val isInitialized: Boolean get() = ::context.isInitialized

    @Volatile
    var ioMode: IoModel = IoModel.NORMAL

    @Volatile
    var useSaf: Boolean = false

    /**
     * SAF 授权�?URI,�?[takePersistableUriPermission] �?[restoreSafTree] 记录�?     * 所�?SAF 路径解析均以此作为授权根,支持任意授权子树�?     */
    @Volatile
    var safTreeUri: Uri? = null

    /**
     * 应用重启后恢复持久化�?SAF 授权�?并启�?SAF 模式�?     * 授权 URI 需由使用方自行持久�?�?SharedPreferences/MMKV)�?     */
    fun restoreSafTree(uri: Uri?) {
        if (uri == null) return
        this.safTreeUri = uri
        this.useSaf = true
    }

    /** Creates an instance-scoped factory without changing the process default. */
    fun scope(): LintFileScope = LintFileScope(this)

    private val shizukuListener = ShizukuUtil.onRequestPermissionResultListener
    private var listenerRegistered = false

    fun init(context: Context, fileConfig: LintFileConfig? = null) {
        this.context = context.applicationContext
        fileConfig?.let {
            this.ioMode = it.ioModel
        }
        if (!listenerRegistered) {
            ShizukuUtil.addListener(shizukuListener)
            listenerRegistered = true
        }
    }

    fun destroy() {
        if (listenerRegistered) {
            ShizukuUtil.removeListener(shizukuListener)
            listenerRegistered = false
        }
    }

}
