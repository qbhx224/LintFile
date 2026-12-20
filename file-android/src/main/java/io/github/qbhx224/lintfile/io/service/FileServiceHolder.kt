// LintFile â€?Stellar user-service connection (single-flight).
package io.github.qbhx224.lintfile.io.service

import android.os.Bundle
import android.os.IBinder
import com.stellar.server.IStellarService
import com.stellar.server.IUserServiceCallback
import io.github.qbhx224.lintfile.io.LintFileConfiguration
import roro.stellar.Stellar
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

object FileServiceHolder {
    private const val BIND_TIMEOUT_MS = 5000L
    private const val SERVICE_VERSION = 1L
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

    private val inFlight = AtomicReference<CountDownLatch?>(null)

    fun ensure(): IFileService? {
        service?.let { return it }
        if (!Stellar.pingBinder()) return null
        if (!Stellar.checkSelfPermission()) return null

        val myLatch = CountDownLatch(1)
        if (!inFlight.compareAndSet(null, myLatch)) {
            val existing = inFlight.get() ?: return service
            existing.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            return service
        }

        try {
            service?.let { return it }
            return bindService(myLatch)
        } finally {
            inFlight.compareAndSet(myLatch, null)
        }
    }

    private fun bindService(latch: CountDownLatch): IFileService? {
        val context = LintFileConfiguration.instance.context
        val args = Bundle().apply {
            putString(ARG_PACKAGE_NAME, context.packageName)
            putString(ARG_CLASS_NAME, ShizukuFileService::class.java.name)
            putString(ARG_PROCESS_NAME_SUFFIX, "file_service")
            putBoolean(ARG_DEBUG, false)
            putLong(ARG_VERSION_CODE, SERVICE_VERSION)
            putInt(ARG_SERVICE_MODE, MODE_ONE_TIME)
        }

        val callback = object : IUserServiceCallback.Stub() {
            override fun onServiceConnected(binder: IBinder?, verificationToken: String?) {
                val s = IFileService.Stub.asInterface(binder)
                service = s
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
                latch.countDown()
            }

            override fun onServiceStartFailed(errorCode: Int, message: String?) {
                latch.countDown()
            }
        }

        return try {
            val svc = Stellar.getService()
            if (svc == null) return null
            val t = svc.startUserService(args, callback)
            if (t == null) return null
            synchronized(this) {
                token = t
                boundCallback = callback
            }
            if (!latch.await(BIND_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                try {
                    svc.stopUserService(t)
                } catch (e: Exception) {
                    // ignore
                }
                synchronized(this) {
                    token = null
                    boundCallback = null
                }
                return null
            }
            service
        } catch (e: Exception) {
            null
        }
    }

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
