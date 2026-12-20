// Modified from io.github.lumkit.io (LintFile, LGPL v2.1), original author: lumkit.
// Modified by qbhx224 on 2026-08-05. See README.md and NOTICE.
// Phase4: public openInputStream / openOutputStream + Shizuku process streams.
package io.github.qbhx224.lintfile.io

import io.github.qbhx224.lintfile.io.path.escapeShellArg
import io.github.qbhx224.lintfile.io.documentReallyUri

import android.os.ParcelFileDescriptor
import io.github.qbhx224.lintfile.io.impl.ShizukuFile
import io.github.qbhx224.lintfile.io.impl.StorageAccessFrameworkFile
import io.github.qbhx224.lintfile.io.service.FileServiceHolder
import io.github.qbhx224.lintfile.io.shell.ShellExecutor
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import roro.stellar.StellarRemoteProcess

@Throws(IOException::class)
fun LintFile.openInputStream(): InputStream =
    when (this) {
        is StorageAccessFrameworkFile -> LintFileConfiguration.instance
            .context
            .contentResolver
            .openInputStream(path.documentReallyUri())
            ?: throw IOException("No such file or directory")

        is ShizukuFile -> newInputStream()

        else -> FileInputStream(path)
    }

@Throws(IOException::class)
fun LintFile.openOutputStream(): OutputStream =
    when (this) {
        is StorageAccessFrameworkFile -> {
            if (!exists()) {
                val parent = getParentFile() as? StorageAccessFrameworkFile
                    ?: throw FileNotFoundException("Cannot resolve parent: $path")
                if (!parent.exists()) {
                    throw FileNotFoundException("No such file or directory: ${parent.path}")
                }
                parent.documentFile?.createFile("application/octet-stream", name)
                    ?: throw FileNotFoundException("Cannot create file: $path")
            }
            LintFileConfiguration.instance.context.contentResolver
                .openOutputStream(path.documentReallyUri(), "rwt")
                ?: throw IOException("No such file or directory")
        }

        is ShizukuFile -> newOutputStream()
        else -> FileOutputStream(path)
    }

/**
 * Shizuku 文件读写:
 * 优先 AIDL 用户服务 openFd;不可用时一次性进程管�?cat / sh -c cat)�? */
private const val PROCESS_WAIT_TIMEOUT_MS = 5 * 60 * 1000L

private fun ShizukuFile.newInputStream(): InputStream {
    FileServiceHolder.ensure()?.let { svc ->
        val fd = try {
            svc.openFd(path, "r")
        } catch (e: Exception) {
            null
        } ?: throw FileNotFoundException("Cannot open file: $path")
        return ParcelFileDescriptor.AutoCloseInputStream(fd)
    }
    if (isDirectory() || !canRead()) throw FileNotFoundException("No such file or directory: $path")
    val process = try {
        ShellExecutor.newProcess(arrayOf("cat", path))
    } catch (e: IOException) {
        throw FileNotFoundException("Cannot open file: $path").initCause(e)
    }
    drainStderr(process)
    val raw = process.inputStream
    return object : InputStream() {
        override fun read(): Int = raw.read()

        override fun read(b: ByteArray?): Int = raw.read(b)

        override fun read(b: ByteArray?, off: Int, len: Int): Int = raw.read(b, off, len)

        override fun available(): Int = raw.available()

        override fun close() {
            try {
                raw.close()
                finishProcess(process, path, isRead = true)
            } finally {
                process.destroy()
            }
        }
    }
}

private fun ShizukuFile.newOutputStream(): OutputStream {
    FileServiceHolder.ensure()?.let { svc ->
        val fd = try {
            svc.openFd(path, "w")
        } catch (e: Exception) {
            null
        } ?: throw FileNotFoundException("Cannot open file for writing: $path")
        return ParcelFileDescriptor.AutoCloseOutputStream(fd)
    }
    if (isDirectory()) throw FileNotFoundException("$path is not a file but a directory")
    if (!exists() && !createNewFile()) {
        throw FileNotFoundException("Cannot create file $path")
    }

    val cmd = "exec cat > " + path.escapeShellArg()
    val process = try {
        ShellExecutor.newProcess(arrayOf("sh", "-c", cmd))
    } catch (e: IOException) {
        throw FileNotFoundException("Cannot open file for writing: $path").initCause(e)
    }
    drainStderr(process)
    val raw = process.outputStream
    return object : OutputStream() {
        override fun write(b: Int) {
            raw.write(b)
        }

        override fun write(b: ByteArray) {
            raw.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            raw.write(b, off, len)
        }

        override fun flush() {
            raw.flush()
        }

        override fun close() {
            try {
                raw.close()
                finishProcess(process, path, isRead = false)
            } finally {
                process.destroy()
            }
        }
    }
}

private fun finishProcess(process: Process, path: String, isRead: Boolean) {
    val action = if (isRead) "read" else "write"
    try {
        val finished = if (process is StellarRemoteProcess) {
            process.waitForTimeout(PROCESS_WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } else {
            process.waitFor(PROCESS_WAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }
        if (!finished) {
            process.destroy()
            throw FileNotFoundException("Timeout while $action file: $path")
        }
        if (process.exitValue() != 0) {
            throw FileNotFoundException("Cannot $action file: $path (exit ${process.exitValue()})")
        }
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        process.destroy()
        throw FileNotFoundException("Cannot $action file: $path").initCause(e)
    }
}

private fun drainStderr(process: Process) {
    Thread({
        try {
            process.errorStream?.use { it.readBytes() }
        } catch (e: Exception) {
            // 流已关闭等正常情�?忽略
        }
    }, "lintfile-process-stderr").apply { isDaemon = true }.start()
}

fun LintFile.readBytes(): ByteArray = openInputStream().use { it.readBytes() }

fun LintFile.writeBytes(bytes: ByteArray) {
    openOutputStream().use { it.write(bytes) }
}

fun LintFile.readText(charset: java.nio.charset.Charset = Charsets.UTF_8): String =
    readBytes().toString(charset)

fun LintFile.writeText(text: String, charset: java.nio.charset.Charset = Charsets.UTF_8) =
    writeBytes(text.toByteArray(charset))

fun LintFile.renameTo(dest: LintFile): Boolean = renameTo(dest.path)
