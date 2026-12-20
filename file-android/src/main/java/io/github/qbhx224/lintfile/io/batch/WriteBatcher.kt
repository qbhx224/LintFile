// LintFile �?write batching buffer.
package io.github.qbhx224.lintfile.io.batch

import android.os.ParcelFileDescriptor
import io.github.qbhx224.lintfile.io.LintFileConfiguration
import io.github.qbhx224.lintfile.io.batchCreateForWrite
import io.github.qbhx224.lintfile.io.batchMkdirs
import io.github.qbhx224.lintfile.io.batchWriteBytes
import io.github.qbhx224.lintfile.io.data.IoModel
import io.github.qbhx224.lintfile.io.file
import io.github.qbhx224.lintfile.io.openOutputStream
import io.github.qbhx224.lintfile.io.path.stripHiddenChar
import io.github.qbhx224.lintfile.io.service.FileServiceHolder

/**
 * 批量写入缓冲:聚合 mkdirs 与小文件�?按阈�?flush 成少�?binder 事务�? */
internal class WriteBatcher(
    private val maxBatchBytes: Int = 900 * 1024,
    private val maxBatchCount: Int = 64,
    private val maxMkdirBatch: Int = 256
) {
    private class PendingWrite(val path: String, val data: ByteArray)

    private val pendingDirs = LinkedHashSet<String>()
    private val pendingWrites = ArrayList<PendingWrite>()
    private var bufferedBytes = 0

    var flushCount: Int = 0
        private set

    fun ensureDir(dirPath: String): Boolean {
        if (DirDeduper.isCached(dirPath)) return false
        pendingDirs.add(dirPath)
        return true
    }

    fun ensureParent(filePath: String): Boolean {
        val parent = filePath.substringBeforeLast('/', "")
        if (parent.isEmpty()) return false
        return ensureDir(parent)
    }

    fun writeSmall(path: String, data: ByteArray): Boolean {
        ensureParent(path)
        pendingWrites.add(PendingWrite(path, data))
        bufferedBytes += data.size
        return if (bufferedBytes >= maxBatchBytes || pendingWrites.size >= maxBatchCount) {
            flush()
            true
        } else {
            false
        }
    }

    fun hasPending(): Boolean = pendingDirs.isNotEmpty() || pendingWrites.isNotEmpty()

    fun flush() {
        flushCount++
        try {
            flushDirs()
            flushWrites()
        } catch (t: Throwable) {
            // JVM tests / Android deps unavailable: swallow
        }
    }

    private fun flushDirs() {
        if (pendingDirs.isEmpty()) return
        val batch = pendingDirs.toList()
        pendingDirs.clear()
        batch.chunked(maxMkdirBatch).forEach { chunk ->
            val results = batchMkdirs(chunk)
            chunk.forEachIndexed { i, p ->
                if (results.getOrElse(i) { false }) {
                    DirDeduper.ensure(p) { true }
                }
            }
        }
    }

    private fun flushWrites() {
        if (pendingWrites.isEmpty()) return
        val batch = pendingWrites.toList()
        pendingWrites.clear()
        bufferedBytes = 0

        var slice = ArrayList<PendingWrite>()
        var sliceBytes = 0
        fun emit() {
            if (slice.isEmpty()) return
            batchWriteBytes(slice.map { it.path }, slice.map { it.data })
            slice = ArrayList()
            sliceBytes = 0
        }
        for (w in batch) {
            if (slice.isNotEmpty() &&
                (slice.size >= maxBatchCount || sliceBytes + w.data.size > maxBatchBytes)
            ) {
                emit()
            }
            slice.add(w)
            sliceBytes += w.data.size
        }
        emit()
    }

    fun openStreamForWrite(filePath: String): ParcelFileDescriptor? {
        val parent = filePath.substringBeforeLast('/', "")
        if (parent.isNotEmpty() && !DirDeduper.isCached(parent)) {
            ensureDir(parent)
            flushDirs()
        }
        val fds = batchCreateForWrite(listOf(filePath), listOf(true))
        return fds.firstOrNull()
    }

    fun isServiceAvailable(): Boolean = try {
        val cfg = LintFileConfiguration.instance
        if (cfg.ioMode != IoModel.SHIZUKU) false
        else FileServiceHolder.ensure() != null
    } catch (t: Throwable) {
        false
    }

    fun openFallbackStream(filePath: String): java.io.OutputStream {
        if (parentNeedsCreate(filePath)) {
            file(filePath.substringBeforeLast('/', "")).mkdirs()
        }
        return file(filePath).openOutputStream()
    }

    private fun parentNeedsCreate(filePath: String): Boolean {
        val parent = filePath.substringBeforeLast('/', "")
        if (parent.isEmpty()) return false
        return !DirDeduper.isCached(parent)
    }
}
