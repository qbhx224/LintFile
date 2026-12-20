package io.github.qbhx224.lintfile.io.batch

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * WriteBatcher 缓冲逻辑单元测试。
 *
 * 注意:flush 内部的 batchMkdirs / batchWriteBytes 在无 Stellar 的
 * JVM 测试环境会走"服务不可用"降级分支(逐条 file().mkdirs 等),
 * 但 dir 路径 /sdcard/... 在 JVM 上创建会失败——因此本测试只验证
 * **缓冲聚合与阈值行为**,不依赖 flush 的底层写成功。
 * 底层批量 API 的正确性由集成测试/设备测试覆盖。
 */
class WriteBatcherTest {

    @Before
    fun setUp() = DirDeduper.invalidateAll()

    @After
    fun tearDown() = DirDeduper.invalidateAll()

    @Test
    fun writeSmall_buffersUntilThreshold_byteLimit() {
        // maxBatchBytes = 100 → 写 60+60 应在第二次触发 flush
        val b = WriteBatcher(maxBatchBytes = 100, maxBatchCount = 64, maxMkdirBatch = 256)
        // 第一次:未满
        assertFalse(b.writeSmall("/tmp/a/x", ByteArray(60)))
        assertEquals(0, b.flushCount)
        // 第二次:60+60=120 ≥ 100 → 自动 flush
        assertTrue(b.writeSmall("/tmp/a/y", ByteArray(60)))
        assertEquals(1, b.flushCount)
        assertFalse(b.hasPending())
    }

    @Test
    fun writeSmall_buffersUntilThreshold_countLimit() {
        val b = WriteBatcher(maxBatchBytes = 1_000_000, maxBatchCount = 3, maxMkdirBatch = 256)
        assertFalse(b.writeSmall("/tmp/c/1", byteArrayOf(1)))
        assertFalse(b.writeSmall("/tmp/c/2", byteArrayOf(1)))
        assertTrue(b.writeSmall("/tmp/c/3", byteArrayOf(1)))
        assertEquals(1, b.flushCount)
    }

    @Test
    fun writeSmall_autoEnsuresParent() {
        val b = WriteBatcher(maxBatchBytes = 10, maxBatchCount = 64, maxMkdirBatch = 256)
        b.writeSmall("/tmp/deep/sub/file.txt", ByteArray(1))
        // flush 后父目录应进入 DirDeduper(即使 JVM 上 mkdir 失败,
        // 这里只验证 pendingDirs 被处理——hasPending false)
        b.flush()
        assertFalse(b.hasPending())
    }

    @Test
    fun ensureDir_dedupsViaDirDeduper() {
        val b = WriteBatcher()
        assertTrue("首次应进缓冲", b.ensureDir("/tmp/dedup-test"))
        assertTrue(b.hasPending())
        // flush 清空缓冲并让 DirDeduper 标记已创建
        // (JVM 上底层 mkdir 可能失败,所以手动补标记)
        b.flush()
        DirDeduper.ensure("/tmp/dedup-test") { true }
        // 缓存命中:不再进缓冲
        assertFalse("缓存命中应跳过", b.ensureDir("/tmp/dedup-test"))
        assertFalse(b.hasPending())
    }

    @Test
    fun flush_withNothingPending_stillIncrementsCount() {
        val b = WriteBatcher()
        b.flush()
        assertEquals(1, b.flushCount)
    }

    @Test
    fun manualFlush_clearsPending() {
        val b = WriteBatcher(maxBatchBytes = 1_000_000, maxBatchCount = 1000)
        b.writeSmall("/tmp/m/1", ByteArray(10))
        assertTrue(b.hasPending())
        b.flush()
        assertFalse(b.hasPending())
        assertEquals(1, b.flushCount)
    }

    @Test
    fun multipleWrites_multipleFlushes() {
        val b = WriteBatcher(maxBatchBytes = 50, maxBatchCount = 64)
        b.writeSmall("/tmp/n/1", ByteArray(40))
        // 40 < 50 → 不 flush
        assertEquals(0, b.flushCount)
        b.writeSmall("/tmp/n/2", ByteArray(40))
        // 80 ≥ 50 → flush
        assertEquals(1, b.flushCount)
        b.writeSmall("/tmp/n/3", ByteArray(40))
        assertEquals(1, b.flushCount)
        b.writeSmall("/tmp/n/4", ByteArray(40))
        assertEquals(2, b.flushCount)
    }

    @Test
    fun ensureParent_takesDirectoryPart() {
        val b = WriteBatcher()
        // /a/b/c.txt → 父目录 /a/b
        assertTrue(b.ensureParent("/a/b/c.txt"))
        // 无父(根文件)→ false
        assertFalse(b.ensureParent("relative.txt"))
    }

    @Test
    fun zeroWidthPath_dedupsWithRealPath() {
        val b = WriteBatcher()
        // 带零宽的路径与真实路径应命中 DirDeduper 同一条目
        DirDeduper.ensure("/tmp/A​ndroid/data") { true }
        assertFalse("零宽路径应命中缓存", b.ensureDir("/tmp/Android/data"))
    }
}
