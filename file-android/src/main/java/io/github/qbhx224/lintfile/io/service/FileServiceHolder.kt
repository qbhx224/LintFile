package io.github.qbhx224.lintfile.io.service

import android.os.Bundle
import android.os.IBinder
import com.stellar.server.IStellarService
import com.stellar.server.IUserServiceCallback
import io.github.qbhx224.lintfile.io.LintFileConfiguration
import roro.stellar.Stellar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 文件服务连接管理:缓存 + 自动重连。
 *
 * Stellar 发布版 API 尚未提供用户服务客户端封装,直接驱动服务端协议:
 * `IStellarService.startUserService(bundle, callback)`。
 *
 * [ensure] 返回 null 表示用户服务不可用(Stellar 未运行/未授权/服务启动失败),
 * 调用方应降级到现有 shell 方案,功能不丢失。
 */
object FileServiceHolder {

    private const val BIND_TIMEOUT_MS = 5000L
    private const val SERVICE_VERSION = 1L

    // UserServiceManager 协议常量(镜像 roro.stellar.server.userservice.UserServiceConstants)
    private const val ARG_PACKAGE_NAME = "stellar:userservice-package"
    private const val ARG_CLASS_NAME = "stellar:userservice-class"
    private const val ARG_PROCESS_NAME_SUFFIX = "stellar:userservice-process-suffix"
    private const val ARG_DEBUG = "stellar:userservice-debug"
    private const val ARG_VERSION_CODE = "stellar:userservice-version"
    private const val ARG_SERVICE_MODE = "stellar:userservice-mode"
    private const val MODE_ONE_TIME = 0

    @Volatile
    private var service: IFileService? = null

    private var token: String? = null
    private var boundCallback: IUserServiceCallback? = null

    /**
     * 获取文件服务;不可用时返回 null(调用方降级)。
     */
    fun ensure(): IFileService? {
        service?.let { return it }
        if (!Stellar.pingBinder()) return null
        if (!Stellar.checkSelfPermission()) return null

        synchronized(this) {
            service?.let { return it }
            val context = LintFileConfiguration.instance.context
            val args = Bundle().apply {
                putString(ARG_PACKAGE_NAME, context.packageName)
                putString(ARG_CLASS_NAME, ShizukuFileService::class.java.name)
                putString(ARG_PROCESS_NAME_SUFFIX, "file_service")
                putBoolean(ARG_DEBUG, false)
                putLong(ARG_VERSION_CODE, SERVICE_VERSION)
                putInt(ARG_SERVICE_MODE, MODE_ONE_TIME)
            }

            val latch = CountDownLatch(1)
            val callback = object : IUserServiceCallback.Stub() {
                override fun onServiceConnected(binder: IBinder?, verificationToken: String?) {
                    val s = IFileService.Stub.asInterface(binder)
                    service = s
                    // 服务进程异常退出时自动失效,下次调用重新绑定
                    try {
                        binder?.linkToDeath(object : IBinder.DeathRecipient {
                            override fun binderDied() {
                                service = null
                            }
                        }, 0)
                    } catch (e: Exception) {
                        // ignore
                    }
                    latch.countDown()
                }

                override fun onServiceDisconnected() {
                    service = null
                }

                override fun onServiceStartFailed(errorCode: Int, message: String?) {
                    latch.countDown()
                }
            }

            try {
                val svc = Stellar.getService()
                if (svc == null) return null
                val t = svc.startUserService(args, callback)
                if (t == null) return null
                token = t
                boundCallback = callback
                if (!latch.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                    // 服务未在超时内连上:停止并降级
                    try {
                        svc.stopUserService(t)
                    } catch (e: Exception) {
                        // ignore
                    }
                    token = null
                    boundCallback = null
                    return null
                }
                return service
            } catch (e: Exception) {
                return null
            }
        }
    }

    /**
     * 主动停止(一般无需调用,ONE_TIME 模式服务随客户端断开自动停止)。
     */
    fun unbind() {
        synchronized(this) {
            val t = token ?: return
            val svc = try {
                Stellar.getService()
            } catch (e: Exception) {
                null
            }
            try {
                svc?.stopUserService(t)
            } catch (e: Exception) {
                // ignore
            }
            token = null
            boundCallback = null
            service = null
        }
    }
}