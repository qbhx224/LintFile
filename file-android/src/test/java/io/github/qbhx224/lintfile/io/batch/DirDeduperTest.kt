package io.github.qbhx224.lintfile.io.batch

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class DirDeduperTest {

    @Before
    fun setUp() = DirDeduper.invalidateAll()

    @After
    fun tearDown() = DirDeduper.invalidateAll()

    @Test
    fun ensure_firstTime_invokesCreate() {
        var calls = 0
        val ok = DirDeduper.ensure("/sdcard/a") { calls++; true }
        assertTrue(ok)
        assertEquals(1, calls)
    }

    @Test
    fun ensure_secondTime_skipsCreate() {
        var calls = 0
        DirDeduper.ensure("/sdcard/a") { calls++; true }
        val ok = DirDeduper.ensure("/sdcard/a") { calls++; true }
        assertTrue(ok)
        assertEquals("第二次应命中缓存", 1, calls)
    }

    @Test
    fun ensure_failedCreate_notCached() {
        var calls = 0
        assertFalse(DirDeduper.ensure("/sdcard/fail") { calls++; false })
        assertFalse(DirDeduper.ensure("/sdcard/fail") { calls++; false })
        assertEquals("失败不应缓存,两次都应尝试", 2, calls)
    }

    @Test
    fun ensure_exceptionInCreate_notCached_andReturnsFalse() {
        assertFalse(
            DirDeduper.ensure("/sdcard/ex") { throw RuntimeException("boom") }
        )
        var calls = 0
        DirDeduper.ensure("/sdcard/ex") { calls++; true }
        assertEquals("异常后应重试", 1, calls)
    }

    @Test
    fun ensure_stripsZeroWidthBeforeCacheKey() {
        var calls = 0
        // 带零宽伪装的路径与真实路径应命中同一缓存条目
        DirDeduper.ensure("/sdcard/A​ndroid/data") { calls++; true }
        DirDeduper.ensure("/sdcard/Android/data") { calls++; true }
        assertEquals(1, calls)
    }

    @Test
    fun invalidate_singlePath_forcesRecreate() {
        var calls = 0
        DirDeduper.ensure("/sdcard/a") { calls++; true }
        DirDeduper.invalidate("/sdcard/a")
        DirDeduper.ensure("/sdcard/a") { calls++; true }
        assertEquals(2, calls)
    }

    @Test
    fun invalidateAll_clearsEverything() {
        var calls = 0
        DirDeduper.ensure("/sdcard/a") { calls++; true }
        DirDeduper.ensure("/sdcard/b") { calls++; true }
        DirDeduper.invalidateAll()
        DirDeduper.ensure("/sdcard/a") { calls++; true }
        DirDeduper.ensure("/sdcard/b") { calls++; true }
        assertEquals(4, calls)
    }

    @Test
    fun isCached_reflectsState() {
        assertFalse(DirDeduper.isCached("/sdcard/x"))
        DirDeduper.ensure("/sdcard/x") { true }
        assertTrue(DirDeduper.isCached("/sdcard/x"))
    }

    @Test
    fun differentPaths_notDeduped() {
        var calls = 0
        DirDeduper.ensure("/sdcard/dir1") { calls++; true }
        DirDeduper.ensure("/sdcard/dir2") { calls++; true }
        assertEquals(2, calls)
    }

    @Test
    fun concurrentEnsure_onlyOneCreate() {
        val createCount = AtomicInteger(0)
        val threads = (1..16).map {
            Thread {
                DirDeduper.ensure("/sdcard/concurrent") {
                    createCount.incrementAndGet()
                    Thread.sleep(50)
                    true
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join(5000) }
        // 锁条保证同路径串行:第一个创建后,其余全部命中缓存
        assertEquals("同路径并发 ensure 只应创建一次", 1, createCount.get())
    }
}
