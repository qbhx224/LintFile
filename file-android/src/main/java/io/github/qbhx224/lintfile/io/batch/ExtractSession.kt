// LintFile v3 Phase2 �?public extraction / bulk-write session API.
package io.github.qbhx224.lintfile.io.batch

import android.os.ParcelFileDescriptor
import io.github.qbhx224.lintfile.io.LintFile
import java.io.Closeable
import java.io.OutputStream

/**
 * 解压 / 批量写会话�? *
 * 将解压循环中的逐项操作聚合为少�?binder 事务:
 * - 目录创建:�?[WriteBatcher] 缓冲,flush 时一�?`mkdirsBatch`
 * - 小文�?�?[ExtractConfig.inlineThreshold]):内联�?`writeBytesBatch`
 * - 大文�?一�?`createForWrite` �?fd,本地流式写入
 *
 * 典型用法(zip 解压):
 * ```kotlin
 * file(destPath).extractSession().use { session ->
 *     ZipInputStream(input).use { zin ->
 *         while (true) {
 *             val entry = zin.nextEntry ?: break
 *             if (entry.isDirectory) {
 *                 session.mkdir(entry.name)
 *             } else {
 *                 session.write(entry.name) { out -> zin.copyTo(out) }
 *             }
 *         }
 *     }
 * }  // close 自动 flush 残留缓冲
 * ```
 *
 * 线程安全:单线程使�?不要跨线程共享同一 session�? */
class ExtractSession internal constructor(
    private val root: String,
    private val config: ExtractConfig
) : Closeable {

    private val batcher = WriteBatcher(
        maxBatchBytes = config.inlineThreshold.coerceAtMost(900 * 1024),
        maxBatchCount = config.maxInlineCount,
        maxMkdirBatch = 256
    )

    private var closed = false

    /** �?flush 次数(诊断)�?*/
    val flushCount: Int get() = batcher.flushCount

    /** 将相对路径解析为绝对路径(root + / + rel,�?strip 零宽)�?*/
    private fun abs(relPath: String): String {
        val clean = relPath.replace('\\', '/').trimStart('/')
        val rootClean = root.trimEnd('/')
        return if (clean.isEmpty()) rootClean else "$rootClean/$clean"
    }

    /**
     * 创建目录(相对 [root])。幂�?内部去重 + 缓冲�?     */
    fun mkdir(relPath: String) {
        check(!closed) { "session closed" }
        val target = abs(relPath)
        if (DirDeduper.isCached(target)) return
        batcher.ensureDir(target)
    }

    /**
     * 写入小文�?数据整体已知)�?     *
     * 数据 �?[ExtractConfig.inlineThreshold] 时进批量缓冲;
     * 超过阈值直接走 fd 流式(不缓存全量到内存)�?     *
     * @return 是否写入成功(false = 会话已关闭或底层失败被吞;可用 [flushAndVerify] 前置检�?
     */
    fun write(relPath: String, data: ByteArray): Boolean {
        check(!closed) { "session closed" }
        val target = abs(relPath)
        return if (data.size <= config.inlineThreshold) {
            batcher.writeSmall(target, data)
            true
        } else {
            writeLarge(target) { it.write(data) }
        }
    }

    /**
     * 流式写入(数据�?[source] 拉取,适合 zip entry 等未知长度场�?�?     *
     * 实现:先拿到一次�?fd(父目录已确保),再把 [source] 的输出灌进去�?     * [source] 收到�?OutputStream 关闭后会同步 flush fd�?     *
     * @return 是否成功(fd 拿到�?source 正常执行�?
     */
    fun write(relPath: String, source: (OutputStream) -> Unit): Boolean {
        check(!closed) { "session closed" }
        val target = abs(relPath)
        return writeLarge(target, source)
    }

    /**
     * 批量小文件写(一次调用多�?�?     * 内部仍受 batcher 阈值约�?超出自动分片 flush�?     */
    fun writeAll(entries: Map<String, ByteArray>): Boolean {
        check(!closed) { "session closed" }
        var allOk = true
        for ((rel, data) in entries) {
            if (!write(rel, data)) allOk = false
        }
        return allOk
    }

    /** 立即 flush 缓冲(目录 + 小文�?�?*/
    fun flush() {
        check(!closed) { "session closed" }
        batcher.flush()
    }

    private fun writeLarge(target: String, source: (OutputStream) -> Unit): Boolean {
        val pfd = openPfd(target)
        if (pfd != null) {
            ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { out ->
                source(out)
            }
            return true
        }
        // 降级:普通输出流
        return try {
            openFallback(target).use { out -> source(out) }
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun openPfd(target: String): ParcelFileDescriptor? {
        // 服务可用时走 createForWrite;不可用返�?null
        if (!batcher.isServiceAvailable()) return null
        // 先把缓冲的父目录刷掉,避免父目录还没建�?open
        if (batcher.hasPending()) batcher.flush()
        return batcher.openStreamForWrite(target)
    }

    private fun openFallback(target: String): java.io.OutputStream =
        batcher.openFallbackStream(target)

    override fun close() {
        if (closed) return
        closed = true
        runCatching { batcher.flush() }
    }
}

/**
 * [ExtractSession] 配置�? *
 * @param inlineThreshold 小文件内联阈�?字节);超过�?fd 流式,不整块进 binder
 * @param maxInlineCount 单次 writeBytesBatch 最大条目数
 */
data class ExtractConfig(
    val inlineThreshold: Int = 256 * 1024,
    val maxInlineCount: Int = 64
)

/**
 * �?[root] 目录下创建解�?批量写会话�? * 调用方负�?[ExtractSession.close](推荐 `use {}`)�? */
fun LintFile.extractSession(config: ExtractConfig = ExtractConfig()): ExtractSession =
    ExtractSession(path, config)
