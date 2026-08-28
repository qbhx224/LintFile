package io.github.qbhx224.lintfile.io.service

import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.File

/**
 * Shizuku 文件服务(用户服务本体)。
 *
 * 由 Shizuku starter 以独立进程启动,进程身份与 adb shell 相同(uid 2000,
 * SELinux u:r:shell:s0,组含 ext_data_rw)——对 /Android/data 的访问行为与
 * shell 完全一致:真实路径在多数设备可直接访问(组权限),受限目录需零宽
 * 伪装路径。因此**路径一律原样使用,不得剥离零宽字符**。
 *
 * 注意:该进程不是合法 Android 应用进程,无系统生命周期;
 * 服务类必须实现 IBinder(继承 AIDL Stub),由 starter 直接实例化。
 */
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
                // dup 传递 fd 给 ParcelFileDescriptor(所有权随客户端关闭释放)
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

    /**
     * 处理服务端的 destroy 事务:
     * Shizuku 使用 16777115,Stellar 使用 0x00FFFFF1——解绑/版本变更时
     * 服务端会回调该方法,在此退出进程。
     */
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
