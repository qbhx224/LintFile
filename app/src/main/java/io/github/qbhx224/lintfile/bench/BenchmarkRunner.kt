package io.github.qbhx224.lintfile.bench

import android.os.Build
import android.os.Environment
import io.github.qbhx224.lintfile.io.LintFileConfiguration
import io.github.qbhx224.lintfile.io.batch.extractSession
import io.github.qbhx224.lintfile.io.batchMkdirs
import io.github.qbhx224.lintfile.io.batchOpenFds
import io.github.qbhx224.lintfile.io.data.IoModel
import io.github.qbhx224.lintfile.io.file
import io.github.qbhx224.lintfile.io.openOutputStream
import io.github.qbhx224.lintfile.io.shell.ShizukuUtil
import roro.stellar.Stellar
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import android.os.ParcelFileDescriptor

/**
 * 基准负载配置。
 *
 * 默认模拟「数百目录 + 数千小文件」的解压形态(对应 300MB zip 的典型 entry 分布)。
 */
data class BenchConfig(
    val dirCount: Int = 200,
    val fileCount: Int = 2000,
    /** 小文件字节数(模拟 zip 小 entry) */
    val smallFileSize: Int = 4096,
    /** 大文件个数与大小(模拟 zip 大 entry,走 fd 流式) */
    val largeFileCount: Int = 8,
    val largeFileSize: Int = 256 * 1024,
    /** DirDeduper 微基准:对同一父目录重复 mkdirs 次数 */
    val repeatMkdirCount: Int = 500,
    /** batchOpenFds 并发写线程数(0 = 单线程) */
    val batchThreads: Int = 0,
) {
    /** 工作集总字节(不含目录) */
    val totalBytes: Long
        get() = fileCount.toLong() * smallFileSize + largeFileCount.toLong() * largeFileSize
}

/** 单条基准结果。 */
data class BenchResult(
    val id: String,
    val name: String,
    val elapsedMs: Long,
    val ops: Int,
    val bytes: Long,
    val success: Boolean,
    val error: String? = null,
) {
    val opsPerSec: Double
        get() = if (elapsedMs <= 0) 0.0 else ops * 1000.0 / elapsedMs

    val mbPerSec: Double
        get() = if (elapsedMs <= 0) 0.0 else (bytes / (1024.0 * 1024.0)) * 1000.0 / elapsedMs

    fun summary(): String {
        val ms = if (elapsedMs >= 1000) String.format("%.2f s", elapsedMs / 1000.0) else "${elapsedMs} ms"
        return if (success) {
            "$ms · ${ops} ops · ${"%.0f".format(opsPerSec)} ops/s · ${"%.1f".format(mbPerSec)} MB/s"
        } else {
            "$ms · FAIL: ${error ?: "unknown"}"
        }
    }
}

/** 环境快照,便于对照不同设备/模式下的结果。 */
data class BenchEnv(
    val sdk: Int = Build.VERSION.SDK_INT,
    val release: String = Build.VERSION.RELEASE ?: "?",
    val ioMode: IoModel = LintFileConfiguration.instance.ioMode,
    val useSaf: Boolean = LintFileConfiguration.instance.useSaf,
    val manageStorage: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            Environment.isExternalStorageManager(),
    val stellarReady: Boolean = try {
        Stellar.pingBinder() && ShizukuUtil.checkPermission()
    } catch (t: Throwable) {
        false
    },
    val zeroWidthLikely: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
) {
    fun describe(): String = buildString {
        append("API $sdk ($release) · ${ioMode.name}")
        if (useSaf) append(" · SAF")
        append(" · MES=").append(if (manageStorage) "Y" else "N")
        append(" · Stellar=").append(if (stellarReady) "Y" else "N")
        append(" · 零宽候选=").append(if (zeroWidthLikely) "Y" else "N")
    }
}

/**
 * 性能基准执行器。
 *
 * 四条路径对比(全部走公开 API,与真实业务调用一致):
 *
 * | id | 名称 | 模拟场景 |
 * |----|------|----------|
 * | naive | 逐文件 mkdirs+openOutputStream | v2 风格解压 / 未优化业务代码 |
 * | extract | ExtractSession 批量 | v3 推荐解压路径 |
 * | batchFd | batchMkdirs + batchOpenFds | SDWManager 导入现有路径 |
 * | dedup | 重复 mkdirs 同一目录 | DirDeduper 去重效果 |
 *
 * 每次 run 使用独立根目录(时间戳),避免跨次缓存污染;
 * 结束后自动删除根目录。
 */
object BenchmarkRunner {

    private val runSeq = java.util.concurrent.atomic.AtomicInteger(0)

    /** 基准根:优先外部存储(测 FUSE/Stellar),不可用则回退应用专属目录。 */
    fun resolveRoot(base: android.content.Context): String {
        val external = Environment.getExternalStorageDirectory().absolutePath
        val candidate = "$external/LintFileBench"
        // 能写外部存储才用它(需要 MES 或低版本运行时权限)
        val probe = java.io.File(candidate)
        return try {
            probe.mkdirs()
            if (probe.canWrite()) candidate else fallbackRoot(base)
        } catch (e: Exception) {
            fallbackRoot(base)
        }
    }

    private fun fallbackRoot(base: android.content.Context): String =
        (base.getExternalFilesDir(null) ?: base.filesDir).absolutePath + "/LintFileBench"

    private fun newRunRoot(baseRoot: String): String =
        "$baseRoot/run_${System.currentTimeMillis()}_${runSeq.incrementAndGet()}"

    private fun deleteQuietly(path: String) {
        runCatching { file(path).deleteRecursively() }
        runCatching { java.io.File(path.stripZero()).deleteRecursively() }
    }

    private fun String.stripZero(): String =
        replace("‍", "").replace("​", "").replace("‌", "")

    /** 生成确定性负载:dir0..dirN,每目录下若干文件 + 若干大文件。 */
    private fun plan(config: BenchConfig): Pair<List<String>, List<Pair<String, ByteArray>>> {
        val dirs = (0 until config.dirCount).map { "d%04d".format(it) }
        val small = ByteArray(config.smallFileSize) { (it % 251).toByte() }
        val large = ByteArray(config.largeFileSize) { (it % 251).toByte() }
        val files = ArrayList<Pair<String, ByteArray>>(config.fileCount + config.largeFileCount)
        val perDir = maxOf(1, config.fileCount / maxOf(1, config.dirCount))
        var n = 0
        while (files.size < config.fileCount) {
            val dir = dirs[n / perDir % dirs.size]
            files += "$dir/f%05d.bin".format(n) to small
            n++
        }
        // 大文件放 d0000,便于流式路径对比
        repeat(config.largeFileCount) { i ->
            files += "d0000/LARGE_%02d.bin".format(i) to large
        }
        return dirs to files
    }

    // ------------------------------------------------------------------
    // 四条路径
    // ------------------------------------------------------------------

    /**
     * A. 逐文件:v2 风格。
     * 每文件:parent.mkdirs + createNewFile + openOutputStream。
     */
    fun runNaive(baseRoot: String, config: BenchConfig): BenchResult {
        val root = newRunRoot(baseRoot)
        val (dirs, files) = plan(config)
        return timed("naive", "逐文件 mkdirs+stream", files.size + dirs.size, config.totalBytes) {
            file(root).mkdirs()
            for (d in dirs) {
                file("$root/$d").mkdirs()
            }
            for ((rel, data) in files) {
                val f = file("$root/$rel")
                val parent = "$root/${rel.substringBeforeLast('/', "")}"
                file(parent).mkdirs()
                if (!f.exists()) f.createNewFile()
                f.openOutputStream().use { out -> out.write(data) }
            }
        }.also { deleteQuietly(root) }
    }

    /**
     * B. ExtractSession:v3 推荐解压路径。
     * mkdir/write 进缓冲,flush 时批量 binder。
     */
    fun runExtractSession(baseRoot: String, config: BenchConfig): BenchResult {
        val root = newRunRoot(baseRoot)
        val (dirs, files) = plan(config)
        return timed("extract", "ExtractSession 批量", files.size + dirs.size, config.totalBytes) {
            file(root).mkdirs()
            file(root).extractSession().use { session ->
                for (d in dirs) session.mkdir(d)
                for ((rel, data) in files) {
                    session.write(rel, data)
                }
            }
        }.also { deleteQuietly(root) }
    }

    /**
     * C. batchMkdirs + batchOpenFds:SDWManager 导入路径。
     * 目录一次批量;文件按 32 个 fd 一批打开再本地写。
     */
    fun runBatchOpenFds(baseRoot: String, config: BenchConfig): BenchResult {
        val root = newRunRoot(baseRoot)
        val (dirs, files) = plan(config)
        return timed("batchFd", "batchMkdirs+batchOpenFds", files.size + dirs.size, config.totalBytes) {
            file(root).mkdirs()
            // 批量建目录
            val dirPaths = dirs.map { "$root/$it" }
            batchMkdirs(dirPaths)
            // 批量开 fd + 写
            val chunk = 32
            var i = 0
            while (i < files.size) {
                val end = minOf(i + chunk, files.size)
                val slice = files.subList(i, end)
                val paths = slice.map { (rel, _) -> "$root/$rel" }
                // 确保父目录(逐文件 mkdirs 会吃 DirDeduper 红利)
                for ((rel, _) in slice) {
                    file("$root/${rel.substringBeforeLast('/', "")}").mkdirs()
                }
                val fds = batchOpenFds(paths, "w")
                for (j in slice.indices) {
                    val pfd = fds.getOrNull(j)
                        ?: throw IOException("openFd null: ${slice[j].first}")
                    ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { out ->
                        out.write(slice[j].second)
                    }
                }
                i = end
            }
        }.also { deleteQuietly(root) }
    }

    /**
     * D. DirDeduper 微基准:同一目录重复 mkdirs。
     * v3 命中缓存后几乎零开销;结果里 ops=repeatMkdirCount。
     */
    fun runDirDedup(baseRoot: String, config: BenchConfig): BenchResult {
        val root = newRunRoot(baseRoot)
        val target = "$root/dedup_target"
        return timed("dedup", "重复 mkdirs(去重)", config.repeatMkdirCount, 0) {
            file(target).mkdirs()
            repeat(config.repeatMkdirCount) {
                file(target).mkdirs()
            }
        }.also { deleteQuietly(root) }
    }

    /**
     * E. 并发 FileServiceHolder:多线程同时 openOutputStream
     * (测 single-flight 锁优化;线程数 = min(8, fileCount/50))。
     */
    fun runConcurrentOpen(baseRoot: String, config: BenchConfig): BenchResult {
        val root = newRunRoot(baseRoot)
        val threadCount = (config.fileCount / 50).coerceIn(2, 8)
        val fileCount = config.fileCount
        val (dirs, files) = plan(config.copy(dirCount = maxOf(config.dirCount, threadCount)))
        return timed("concurrent", "并发 openOutputStream ×$threadCount", fileCount, config.totalBytes) {
            file(root).mkdirs()
            for (d in dirs) file("$root/$d").mkdirs()
            val pool = Executors.newFixedThreadPool(threadCount)
            val done = CountDownLatch(fileCount)
            val failures = AtomicInteger(0)
            val data = ByteArray(config.smallFileSize) { 1 }
            for (i in 0 until fileCount) {
                val rel = files[i % files.size].first
                pool.execute {
                    try {
                        val f = file("$root/cc_$i.bin")
                        f.openOutputStream().use { it.write(data) }
                    } catch (e: Throwable) {
                        failures.incrementAndGet()
                    } finally {
                        done.countDown()
                    }
                }
            }
            done.await(120, TimeUnit.SECONDS)
            pool.shutdown()
            if (failures.get() > 0) throw IOException("${failures.get()} concurrent writes failed")
        }.also { deleteQuietly(root) }
    }

    /** 跑完整套件(顺序执行,避免互相干扰)。 */
    fun runSuite(
        baseRoot: String,
        config: BenchConfig,
        includeConcurrent: Boolean = true,
        onProgress: (BenchResult) -> Unit = {},
    ): List<BenchResult> {
        val results = mutableListOf<BenchResult>()
        fun step(r: BenchResult) {
            results += r
            onProgress(r)
        }
        step(runNaive(baseRoot, config))
        step(runExtractSession(baseRoot, config))
        step(runBatchOpenFds(baseRoot, config))
        step(runDirDedup(baseRoot, config))
        if (includeConcurrent) step(runConcurrentOpen(baseRoot, config))
        return results
    }

    // ------------------------------------------------------------------

    private fun timed(
        id: String,
        name: String,
        ops: Int,
        bytes: Long,
        block: () -> Unit,
    ): BenchResult {
        val t0 = System.nanoTime()
        return try {
            block()
            val ms = (System.nanoTime() - t0) / 1_000_000
            BenchResult(id, name, ms, ops, bytes, success = true)
        } catch (t: Throwable) {
            val ms = (System.nanoTime() - t0) / 1_000_000
            BenchResult(id, name, ms, ops, bytes, success = false, error = t.message ?: t::class.simpleName)
        }
    }
}
