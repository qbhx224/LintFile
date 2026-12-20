// Modified from io.github.lumkit.io (LintFile, LGPL v2.1), original author: lumkit.
// Modified by qbhx224 on 2026-08-05. See README.md and NOTICE.
package io.github.qbhx224.lintfile.io.shell

import roro.stellar.Stellar
import java.io.IOException

object ShellExecutor {
    private var extraEnvPath: String? = ""
    private var defaultEnvPath = ""

    fun setExtraEnvPath(extraEnvPath: String) {
        ShellExecutor.extraEnvPath = extraEnvPath
    }

    private fun getEnvPath(): String? {
        if (!extraEnvPath.isNullOrBlank()) {
            if (defaultEnvPath.isEmpty()) {
                defaultEnvPath = try {
                    val process = Runtime.getRuntime().exec("sh")
                    val outputStream = process.outputStream
                    outputStream.write("echo \$PATH".toByteArray())
                    outputStream.flush()
                    outputStream.close()
                    val inputStream = process.inputStream
                    val cache = ByteArray(16384)
                    val length = inputStream.read(cache)
                    inputStream.close()
                    process.destroy()
                    val path = String(cache, 0, length).trim { it <= ' ' }
                    if (path.isNotEmpty()) {
                        path
                    } else {
                        throw RuntimeException("未能获取到\$PATH参数")
                    }
                } catch (ex: Exception) {
                    "/sbin:/system/sbin:/system/bin:/system/xbin:/odm/bin:/vendor/bin:/vendor/xbin"
                }
            }
            val path = defaultEnvPath
            return "PATH=$path:$extraEnvPath"
        }
        return null
    }

    @Throws(IOException::class)
    fun getRuntime(): Process? {
        val env = getEnvPath()
        val process = Runtime.getRuntime().exec("sh")
        if (env != null) {
            val outputStream = process.outputStream
            outputStream.write("export ".toByteArray())
            outputStream.write(env.toByteArray())
            outputStream.write("\n".toByteArray())
            outputStream.flush()
        }
        return process
    }

    @Throws(IOException::class)
    fun getShizukuProcess(run: String = "sh"): Process? {
        val env = getEnvPath()
        val process = startStellarProcess(arrayOf(run), if (env != null) arrayOf(env) else null)
        if (env != null) {
            val outputStream = process.outputStream
            outputStream.write("export ".toByteArray())
            outputStream.write(env.toByteArray())
            outputStream.write("\n".toByteArray())
            outputStream.flush()
        }
        return process
    }

    /**
     * 启动一次�?Shizuku 进程(�?`cat` 读文�?`sh -c` 写文�?�?
     *
     * 数据经进程管�?ParcelFileDescriptor)在应用与远程进程间传�?
     * 不依赖跨 SELinux 域的共享文件�?
     */
    @Throws(IOException::class)
    internal fun newProcess(cmd: Array<String>): Process {
        val env = getEnvPath()
        return startStellarProcess(cmd, if (env != null) arrayOf(env) else null)
    }

    /**
     * 通过 Stellar 创建特权进程�?
     *
     * Stellar 重新启用�?public �?`newProcess`(Shizuku 13.1.5 起为 private),
     * 直接调用即可;进程�?Stellar 服务的身�?ADB uid 2000 �?root uid 0)运行�?
     */
    @Throws(IOException::class)
    private fun startStellarProcess(cmd: Array<String>, env: Array<String>?): Process {
        return try {
            @Suppress("UNCHECKED_CAST")
            Stellar.newProcess(cmd as Array<String?>, env as Array<String?>?, null)
        } catch (e: Exception) {
            throw IOException("Cannot start Stellar process: Stellar service is unavailable", e)
        }
    }
}
