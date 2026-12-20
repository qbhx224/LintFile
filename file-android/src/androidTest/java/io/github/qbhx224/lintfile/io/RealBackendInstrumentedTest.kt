package io.github.qbhx224.lintfile.io

import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.qbhx224.lintfile.io.service.FileServiceHolder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** Real-device smoke tests. SAF and Shizuku cases skip when the device is not provisioned. */
@RunWith(AndroidJUnit4::class)
class RealBackendInstrumentedTest {
    @Test
    fun saf_createWriteReadDelete_usesRealDocumentsProvider() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val permission = context.contentResolver.persistedUriPermissions
            .firstOrNull { it.isReadPermission && it.isWritePermission }
        assumeNotNull(permission)
        val tree = DocumentFile.fromTreeUri(context, permission!!.uri)
        assumeNotNull(tree)
        val child = tree!!.createFile("application/octet-stream", "lintfile-test-${System.nanoTime()}.bin")
        assumeNotNull(child)
        val payload = byteArrayOf(1, 2, 3, 5, 8)
        context.contentResolver.openOutputStream(child!!.uri, "rwt")!!.use { it.write(payload) }
        val actual = context.contentResolver.openInputStream(child.uri)!!.use { it.readBytes() }
        assertArrayEquals(payload, actual)
        assertEquals(true, child.delete())
    }

    @Test
    fun shizuku_stat_usesRealUserService() {
        val service = FileServiceHolder.ensure()
        assumeNotNull(service)
        val entry = service!!.stat(arrayOf(Environment.getExternalStorageDirectory().absolutePath))[0]
        assertNotNull(entry)
    }
}