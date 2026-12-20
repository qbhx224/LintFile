package io.github.qbhx224.lintfile.io

import io.github.qbhx224.lintfile.io.backend.DefaultFile
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class UnifiedApiTest {
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("lintfile-unified-api").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun readWriteBytesAndText_roundTrip() {
        val bin = DefaultFile(File(tempDir, "data.bin").absolutePath)
        val payload = byteArrayOf(1, 3, 5, 7, 9)
        bin.writeBytes(payload)
        assertArrayEquals(payload, bin.readBytes())

        val txt = DefaultFile(File(tempDir, "note.txt").absolutePath)
        txt.writeText("hello lintfile")
        assertEquals("hello lintfile", txt.readText())
    }

    @Test
    fun renameToLintFile_movesFile() {
        val src = DefaultFile(File(tempDir, "src.txt").absolutePath)
        val dst = DefaultFile(File(tempDir, "dst.txt").absolutePath)
        src.writeText("moved")

        assertTrue(src.renameTo(dst))
        assertFalse(src.exists())
        assertTrue(dst.exists())
        assertEquals("moved", dst.readText())
    }

    @Test
    fun scopeBatchStat_returnsInfoAndNullForMissing() {
        val existing = DefaultFile(File(tempDir, "exists.txt").absolutePath)
        existing.writeText("abcd")
        val missingPath = File(tempDir, "missing.txt").absolutePath

        val scope = LintFileScope(LintFileConfiguration()) { DefaultFile(it) }
        val result = scope.batchStat(listOf(existing.path, missingPath))

        assertNotNull(result[existing.path])
        assertEquals("exists.txt", result[existing.path]?.name)
        assertEquals(4L, result[existing.path]?.size)
        assertTrue(result[existing.path]?.isFile == true)
        assertNull(result[missingPath])
    }
}
