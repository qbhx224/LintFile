package io.github.qbhx224.lintfile.io.service

import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.File

class ShizukuFileService : IFileService.Stub() {

    override fun stat(paths: Array<String>): Array<FileEntry?> {
        if (paths.isEmpty()) return arrayOf()
        val result = arrayOfNulls<FileEntry>(paths.size)
        for (i in paths.indices) {
            val p = paths[i] ?: continue
            try {
                val st = Os.stat(p)
                val entry = FileEntry()
                entry.name = p.substringAfterLast('/')
                entry.type = when {
                    OsConstants.S_ISDIR(st.st_mode) -> TYPE_DIR
                    OsConstants.S_ISREG(st.st_mode) -> TYPE_FILE
                    else -> TYPE_OTHER
                }
                entry.size = st.st_size
                entry.lastModified = st.st_mtime * 1000
                result[i] = entry
            } catch (e: ErrnoException) {
                result[i] = null
            }
        }
        return result
    }

    override fun listDir(path: String): Array<FileEntry>? {
        val dir = File(path)
        if (!dir.isDirectory) return null
        val files = dir.listFiles() ?: return null
        val result = arrayOfNulls<FileEntry>(files.size)
        for (i in files.indices) {
            val f = files[i]
            val entry = FileEntry()
            entry.name = f.name
            entry.type = when {
                f.isDirectory -> TYPE_DIR
                f.isFile -> TYPE_FILE
                else -> TYPE_OTHER
            }
            entry.size = f.length()
            entry.lastModified = f.lastModified()
            result[i] = entry
        }
        @Suppress("UNCHECKED_CAST")
        return result as Array<FileEntry>
    }

    override fun openFd(path: String, mode: String): ParcelFileDescriptor? {
        val flags = when (mode) {
            "w" -> OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_TRUNC
            "rw" -> OsConstants.O_RDWR or OsConstants.O_CREAT
            else -> OsConstants.O_RDONLY
        }
        return try {
            val osFd = Os.open(path, flags, 420)
            try {
                if (mode != "w" && "rw" != mode && OsConstants.S_ISDIR(Os.fstat(osFd).st_mode)) {
                    return null
                }
                ParcelFileDescriptor.dup(osFd)
            } finally {
                try {
                    Os.close(osFd)
                } catch (e: ErrnoException) {
                    // ignore
                }
            }
        } catch (e: ErrnoException) {
            Log.w(TAG, "openFd failed: $path (${e.errno})")
            null
        } catch (e: Exception) {
            Log.w(TAG, "openFd failed: $path (${e.message})")
            null
        }
    }

    override fun readBytes(path: String, maxLen: Int): ByteArray? {
        return try {
            val file = File(path)
            if (!file.isFile || maxLen == 0) return null
            val len = if (maxLen > 0) maxLen.coerceAtMost(file.length().toInt()) else file.length().toInt()
            file.inputStream().use {
                it.readBytes().let { bytes -> bytes.takeIf { bytes.size <= len } ?: bytes.copyOfRange(0, len) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "readBytes failed: $path (${e.message})")
            null
        }
    }

    override fun writeBytes(path: String, data: ByteArray): Boolean =
        try {
            File(path).writeBytes(data)
            true
        } catch (e: Exception) {
            Log.w(TAG, "writeBytes failed: $path (${e.message})")
            false
        }

    override fun createNewFile(path: String): Boolean =
        try {
            File(path).createNewFile()
        } catch (e: Exception) {
            Log.w(TAG, "createNewFile failed: $path (${e.message})")
            false
        }

    override fun mkdir(path: String): Boolean =
        try {
            File(path).mkdir()
        } catch (e: Exception) {
            false
        }

    override fun mkdirs(path: String): Boolean =
        try {
            File(path).mkdirs()
        } catch (e: Exception) {
            false
        }

    override fun delete(path: String): Boolean =
        try {
            File(path).delete()
        } catch (e: Exception) {
            false
        }

    override fun deleteRecursively(path: String): Boolean =
        try {
            File(path).deleteRecursively()
        } catch (e: Exception) {
            false
        }

    override fun rename(from: String, to: String): Boolean =
        try {
            File(from).renameTo(File(to))
        } catch (e: Exception) {
            false
        }

    override fun openFds(paths: Array<String>, mode: String): Array<ParcelFileDescriptor?> =
        Array(paths.size) { i -> openFd(paths[i], mode) }

    override fun writeBytesBatch(paths: Array<String>, data: ByteArray, lengths: IntArray): BooleanArray {
        val len = minOf(paths.size, lengths.size)
        if (lengths.any { it < 0 } || lengths.sum() != data.size) {
            return BooleanArray(len) { false }
        }
        var offset = 0
        return BooleanArray(len) { i ->
            val fileLen = lengths[i]
            try {
                File(paths[i]).writeBytes(data.copyOfRange(offset, offset + fileLen))
                true
            } catch (e: Exception) {
                Log.w(TAG, "writeBytesBatch failed: ${paths[i]} (${e.message})")
                false
            } finally {
                offset += fileLen
            }
        }
    }

    override fun mkdirsBatch(paths: Array<String>): BooleanArray =
        BooleanArray(paths.size) { i ->
            val p = paths.getOrNull(i)
            if (p.isNullOrEmpty()) return@BooleanArray false
            try {
                File(p).mkdirs()
            } catch (e: Exception) {
                false
            }
        }

    override fun createForWrite(
        paths: Array<String>,
        makeParents: BooleanArray
    ): Array<ParcelFileDescriptor?> {
        return Array(paths.size) { i ->
            val p = paths.getOrNull(i)
            if (p.isNullOrEmpty()) return@Array null
            try {
                if (i < makeParents.size && makeParents[i]) {
                    File(p).parentFile?.mkdirs()
                }
                openFd(p, "w")
            } catch (e: Exception) {
                null
            }
        }
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == 16777115 || code == 0x00FFFFF1) {
            Log.i(TAG, "destroy requested, exiting")
            Thread { System.exit(0) }.start()
            return true
        }
        return super.onTransact(code, data, reply, flags)
    }

    companion object {
        private const val TAG = "LintFileService"
    }
}
