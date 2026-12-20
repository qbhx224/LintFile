package io.github.qbhx224.lintfile.io

import io.github.qbhx224.lintfile.io.impl.buildDeleteCommand
import io.github.qbhx224.lintfile.io.impl.buildDeleteRecursivelyCommand
import io.github.qbhx224.lintfile.io.path.disguisedWith
import io.github.qbhx224.lintfile.io.path.escapeShellArg
import io.github.qbhx224.lintfile.io.path.lockedSubtreeRoot
import io.github.qbhx224.lintfile.io.path.stripHiddenChar
import io.github.qbhx224.lintfile.io.shell.parseLsLaOutput
import io.github.qbhx224.lintfile.io.shell.parseLsOutput
import io.github.qbhx224.lintfile.io.shell.parseStatSecondsToMillis
import io.github.qbhx224.lintfile.io.shell.parseStatSize
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class IoUtilsTest {
    @Test
    fun escapeShellArg_basic() {
        assertEquals("'abc'", "abc".escapeShellArg())
    }

    @Test
    fun escapeShellArg_withSingleQuote() {
        assertEquals("'a'\\''b'", "a'b".escapeShellArg())
    }

    @Test
    fun stripHiddenChar_removesAllZeroWidthChars() {
        assertEquals(
            "/storage/emulated/0/Android/data/com.x",
            "/storage/emulated/0/A​ndroid/data/com.x".stripHiddenChar()
        )
    }

    @Test
    fun disguisedWith_replacesFirstAndroidOnly() {
        assertEquals(
            "/storage/emulated/0/A​ndroid/data/com.android.chrome",
            "/storage/emulated/0/Android/data/com.android.chrome".disguisedWith("A​ndroid")
        )
    }

    @Test
    fun lockedSubtreeRoot_dataPackage() {
        assertEquals(
            "/storage/emulated/0/Android/data/com.example.app",
            "/storage/emulated/0/Android/data/com.example.app/files/a.txt".lockedSubtreeRoot()
        )
    }

    @Test
    fun lockedSubtreeRoot_dataLayerExact() {
        assertEquals("/storage/emulated/0/Android/data", "/storage/emulated/0/Android/data".lockedSubtreeRoot())
        assertEquals("/storage/emulated/0/Android/obb", "/storage/emulated/0/Android/obb".lockedSubtreeRoot())
    }

    @Test
    fun lockedSubtreeRoot_nonAndroidIsNull() {
        assertNull("/sdcard/Download/a.txt".lockedSubtreeRoot())
    }

    @Test
    fun parseStatSecondsToMillis_convertsSecondsToMillis() {
        assertEquals(1_785_820_297_000L, "1785820297".parseStatSecondsToMillis())
    }

    @Test
    fun parseLsOutput_filtersDotEntriesAndEmpties() {
        assertArrayEquals(arrayOf("a", "b c"), ".\n..\na\nb c".parseLsOutput())
    }

    @Test
    fun buildDeleteCommand_matchesJavaFileSemantics() {
        val path = "/sdcard/Download/a'b"
        val arg = path.escapeShellArg()
        assertEquals("[ -e $arg ] && (rm -f $arg || rmdir $arg) && echo 1 || echo 0", buildDeleteCommand(path))
    }

    @Test
    fun buildDeleteRecursivelyCommand_matches() {
        val path = "/sdcard/Download/target"
        val arg = path.escapeShellArg()
        assertEquals("[ -e $arg ] && rm -rf $arg && echo 1 || echo 0", buildDeleteRecursivelyCommand(path))
    }

    @Test
    fun parseLsLaOutput_regularFile() {
        val expected = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).parse("2026-08-04 14:41")!!.time
        val line = "-rw-rw---- 1 u0_a210 media_rw    2 2026-08-04 14:41 report.txt"
        val info = line.parseLsLaOutput().first()
        assertEquals(LintFileInfo("report.txt", 2, expected, false, true), info)
    }
}
