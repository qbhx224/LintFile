package io.github.qbhx224.lintfile.io.service

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import io.github.qbhx224.lintfile.io.LintFileConfiguration
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 文件服务连接管理:缓存 + 自动重连。
 *
 * [ensure] 返回 null 表示用户服务不可用(Shizuku 未运行/未授权/服务启动失败),
 * 调用方应降级到现有 shell 方案,功能不丢失。
 */
object FileServiceHolder {

    private const val BIND_TIMEOUT_MS = 3000L
    private const val SERVICE_VERSION = 1

    @Volatile
    private var service: IFileService? = null

    private var boundArgs: Shizuku.UserServiceArgs? = null
    private var boundConn: ServiceConnection? = null

    /**
     * 获取文件服务;不可用时返回 null(调用方降级)。
     */
    fun ensure(): IFileService? {
        service?.let { return it }
        if (!Shizuku.pingBinder()) return null
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) return null

        synchronized(this) {
            service?.let { return it }
            val context = LintFileConfiguration.instance.context
            val args = Shizuku.UserServiceArgs(
                ComponentName(context.packageName, ShizukuFileService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("file_service")
                .version(SERVICE_VERSION)
                .debuggable(false)

            val latch = CountDownLatch(1)
            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    service = IFileService.Stub.asInterface(binder)
                    latch.countDown()
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    service = null
                }
            }

            try {
                Shizuku.bindUserService(args, conn)
                if (!latch.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                    // 服务未在超时内连上:解绑并降级
                    try {
                        Shizuku.unbindUserService(args, conn, false)
                    } catch (e: Exception) {
                        // ignore
                    }
                    return null
                }
                boundArgs = args
                boundConn = conn
                return service
            } catch (e: Exception) {
                return null
            }
        }
    }

    /**
     * 主动解绑(一般无需调用,非 daemon 服务随应用进程退出)。
     */
    fun unbind() {
        synchronized(this) {
            val args = boundArgs ?: return
            val conn = boundConn ?: return
            try {
                Shizuku.unbindUserService(args, conn, false)
            } catch (e: Exception) {
                // ignore
            }
            boundArgs = null
            boundConn = null
            service = null
        }
    }
}
