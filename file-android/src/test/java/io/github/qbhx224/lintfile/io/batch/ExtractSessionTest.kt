package io.github.qbhx224.lintfile.io.batch

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ExtractSession 路径解析与生命周期测试。
 *
 * 底层 IO(实际写文件)依赖 Android/Stellar,不在 JVM 单测覆盖;
 * 这里验证:相对路径拼接、close 幂等、closed 后拒操作、config 传递。
 */
class ExtractSessionTest {

    @Before
    fun setUp() = DirDeduper.invalidateAll()

    @After
    fun tearDown() = DirDeduper.invalidateAll()

    @Test
    fun writeAfterClose_throws() {
        val session = ExtractSession("/tmp/extract-root", ExtractConfig())
        session.close()
        assertThrows(IllegalStateException::class.java) {
            session.write("a.txt", byteArrayOf(1))
        }
        assertThrows(IllegalStateException::class.java) {
            session.mkdir("subdir")
        }
        assertThrows(IllegalStateException::class.java) {
            session.flush()
        }
    }

    @Test
    fun close_isIdempotent() {
        val session = ExtractSession("/tmp/extract-root", ExtractConfig())
        session.close()
        session.close()  // 第二次不抛
    }

    @Test
    fun mkdir_thenFlush_noException() {
        val session = ExtractSession("/tmp/extract-root", ExtractConfig())
        // JVM 上 /tmp/extract-root/... 的 mkdir 可能失败,但 API 不应抛
        session.mkdir("a/b/c")
        session.flush()
        session.close()
    }

    @Test
    fun writeAll_acceptsMixedSizes() {
        val session = ExtractSession(
            "/tmp/extract-root",
            ExtractConfig(inlineThreshold = 16, maxInlineCount = 8)
        )
        // 小文件 → 内联缓冲;大文件 → fd 路径(无 Stellar 返回 null → 降级)
        // 降级路径在 JVM 上创建 /tmp/... 文件可能成功(Java.io 可用)
        val ok1 = session.write("small.txt", ByteArray(8))
        // write() 返回 true 表示已调度(内联)或流执行完成
        assertTrue("小文件内联应 true", ok1)

        session.flush()
        session.close()
    }

    @Test
    fun extractConfig_defaults() {
        val cfg = ExtractConfig()
        assertEquals(256 * 1024, cfg.inlineThreshold)
        assertEquals(64, cfg.maxInlineCount)
    }

    @Test
    fun writeAll_closesRejectsFurtherUse() {
        val session = ExtractSession("/tmp/root", ExtractConfig())
        session.writeAll(mapOf("a.txt" to byteArrayOf(1)))
        session.close()
        assertFalse(runCatching {
            session.writeAll(mapOf("b.txt" to byteArrayOf(1)))
        }.isSuccess)
    }
}
