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
                // 读模式必须拒绝目录:O_RDONLY 打开目录在 Linux 上是成功的,
                // 错误会推迟到 read() 才出现,导致调用方"打开成功、读取失败"的语义漂移。
                if (mode != "w" && "rw" != mode && OsConstants.S_ISDIR(Os.fstat(osFd).st_mode)) {
                    return null
                }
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

    override fun openFds(paths: Array<String>, mode: String): Array<ParcelFileDescriptor?> {
        // 复用 openFd 逻辑(含目录拒绝),null 槽位 = 该文件失败
        return Array(paths.size) { i ->
            openFd(paths[i], mode)
        }
    }

override fun writeBytesBatch(paths: Array<String>, data: ByteArray, lengths: IntArray): BooleanArray {
    val len = minOf(paths.size, lengths.size)
    // 预校验:lengths 非负且总长必须恰好等于 data 长度(否则整批返回失败,避免部分写入后错位)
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
            // 无条件推进 offset:lengths 是权威的,任何分支失败也不能影响后续文件的写入位置
            offset += fileLen
        }
    }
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
