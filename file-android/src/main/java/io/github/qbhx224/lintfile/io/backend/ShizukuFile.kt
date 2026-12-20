// Modified from io.github.lumkit.io (LintFile, LGPL v2.1), original author: lumkit.
// Modified by qbhx224 on 2026-08-05. See README.md and NOTICE.
package io.github.qbhx224.lintfile.io.backend

import io.github.qbhx224.lintfile.io.path.escapeShellArg
import io.github.qbhx224.lintfile.io.path.stripHiddenChar
import io.github.qbhx224.lintfile.io.shell.parseLsLaOutput
import io.github.qbhx224.lintfile.io.shell.parseLsOutput
import io.github.qbhx224.lintfile.io.shell.parseStatSecondsToMillis
import io.github.qbhx224.lintfile.io.shell.parseStatSize

import io.github.qbhx224.lintfile.io.LintFile
import io.github.qbhx224.lintfile.io.LintFileInfo
import io.github.qbhx224.lintfile.io.batch.DirDeduper
import io.github.qbhx224.lintfile.io.service.FileEntry
import io.github.qbhx224.lintfile.io.service.FileServiceHolder
import io.github.qbhx224.lintfile.io.service.IFileService
import io.github.qbhx224.lintfile.io.service.TYPE_DIR
import io.github.qbhx224.lintfile.io.service.TYPE_FILE
import io.github.qbhx224.lintfile.io.shell.AdbShellPublic
import io.github.qbhx224.lintfile.io.shell.ShellException
import java.io.File

/**
 * Shizuku 文件实现�?
 *
 * 优先�?AIDL 用户服务([FileServiceHolder])——一�?binder 直达文件系统,
 * �?shell 进程与全局锁开销;服务不可�?Shizuku 未运�?未授�?启动失败)
 * 时自动降级为 shell 命令方案,功能不丢失�?
 *
 * 路径原样传入(含零宽伪装字�?,服务端与 shell 均不得剥离�?
 */
class ShizukuFile : LintFile {

    constructor(path: String) : super(path)
    constructor(file: LintFile) : super(file)
    constructor(file: LintFile, child: String) : super(file, child)

    // 注意:不能 stripHiddenChar!零宽连接符路径是绕过 FUSE �?/Android/data
    // 拦截的关�?FUSE 按路径拦�?shell 同样被拦),剥掉后受限目录将无法访问�?
    private fun safeArg(value: String): String = value.escapeShellArg()

    private val svc: IFileService?
        get() = FileServiceHolder.ensure()

    override fun exists(): Boolean {
        val s = svc
        if (s != null) return s.stat(arrayOf(path))[0] != null
        return try {
            AdbShellPublic.doCmdSync("[ -e ${safeArg(path)} ] && echo 1 || echo 0") == "1"
        } catch (e: ShellException) {
            false
        }
    }

    override fun getParent(): String = _file.parent?.stripHiddenChar() ?: ""

    override fun getParentFile(): LintFile = ShizukuFile(getParent())

    override fun canRead(): Boolean =
        try {
            AdbShellPublic.doCmdSync("[ -r ${safeArg(path)} ] && echo 1 || echo 0") == "1"
        } catch (e: ShellException) {
            false
        }

    override fun canWrite(): Boolean =
        try {
            AdbShellPublic.doCmdSync("[ -w ${safeArg(path)} ] && echo 1 || echo 0") == "1"
        } catch (e: ShellException) {
            false
        }

    override fun isDirectory(): Boolean {
        val s = svc
        if (s != null) return s.stat(arrayOf(path))[0]?.type == TYPE_DIR
        return try {
            AdbShellPublic.doCmdSync("[ -d ${safeArg(path)} ] && echo 1 || echo 0") == "1"
        } catch (e: ShellException) {
            false
        }
    }

    override fun isFile(): Boolean {
        val s = svc
        if (s != null) return s.stat(arrayOf(path))[0]?.type == TYPE_FILE
        return try {
            AdbShellPublic.doCmdSync("[ -f ${safeArg(path)} ] && echo 1 || echo 0") == "1"
        } catch (e: ShellException) {
            false
        }
    }

    override fun lastModified(): Long {
        val s = svc
        if (s != null) return s.stat(arrayOf(path))[0]?.lastModified ?: 0
        return try {
            AdbShellPublic.doCmdSync("stat -c '%Y' ${safeArg(path)}").parseStatSecondsToMillis()
        } catch (e: Exception) {
            0
        }
    }

    override fun length(): Long {
        val s = svc
        if (s != null) return s.stat(arrayOf(path))[0]?.size ?: 0
        return try {
            AdbShellPublic.doCmdSync("stat -c '%s' ${safeArg(path)}").parseStatSize()
        } catch (e: Exception) {
            0
        }
    }

    override fun createNewFile(): Boolean {
        val s = svc
        if (s != null) return s.createNewFile(path)
        return try {
            AdbShellPublic.doCmdSync("[ ! -e ${safeArg(path)} ] && echo -n > ${safeArg(path)} && echo 1 || echo 0") == "1"
        } catch (e: ShellException) {
            false
        }
    }

    override fun delete(): Boolean {
        val s = svc
        val ok = if (s != null) {
            s.delete(path)
        } else {
            try {
                AdbShellPublic.doCmdSync(io.github.qbhx224.lintfile.io.shell.buildDeleteCommand(path)) == "1"
            } catch (e: ShellException) {
                false
            }
        }
        // 目录被删�?�?含自�?�?mkdirs 缓存全部失效
        if (ok) DirDeduper.invalidate(path)
        return ok
    }

    override fun deleteRecursively(): Boolean {
        val s = svc
        val ok = if (s != null) {
            s.deleteRecursively(path)
        } else {
            try {
                AdbShellPublic.doCmdSync(io.github.qbhx224.lintfile.io.shell.buildDeleteRecursivelyCommand(path)) == "1"
            } catch (e: ShellException) {
                false
            }
        }
        if (ok) DirDeduper.invalidate(path)
        return ok
    }

    override fun list(): Array<String> {
        val s = svc
        if (s != null) {
            if (!isDirectory()) return arrayOf()
            return s.listDir(path)?.map { it.name ?: "" }?.filter { it.isNotEmpty() }?.toTypedArray() ?: arrayOf()
        }
        if (!isDirectory())
            return arrayOf()
        val cmd = "ls -a ${safeArg(path)}"

        return try {
            AdbShellPublic.doCmdSync(cmd).parseLsOutput()
        } catch (e: ShellException) {
            arrayOf()
        }
    }

    override fun list(filter: (String) -> Boolean): Array<String> = list().filter { filter(it) }.toTypedArray()

    override fun listFiles(): Array<LintFile> = list().map { ShizukuFile(File(path, it).absolutePath) }.toTypedArray()

    override fun listFiles(filter: (LintFile) -> Boolean): Array<LintFile> = listFiles().filter { filter(it) }.toTypedArray()

    override fun listFilesWithAttributes(): Array<LintFileInfo> {
        val s = svc
        if (s != null) {
            if (!isDirectory()) return arrayOf()
            // 一�?binder 调用返回整目录条目属�?
            return s.listDir(path)
                ?.map { it.toLintFileInfo() }
                ?.toTypedArray() ?: arrayOf()
        }
        if (!isDirectory())
            return arrayOf()
        // 一�?shell 调用返回整目录条�?避免逐文�?stat 的串行往�?
        return try {
            AdbShellPublic.doCmdSync("ls -la ${safeArg(path)}").parseLsLaOutput()
        } catch (e: ShellException) {
            arrayOf()
        }
    }

    override fun mkdirs(): Boolean = DirDeduper.ensure(path) {
        val s = svc
        if (s != null) return@ensure s.mkdirs(path)
        try {
            AdbShellPublic.doCmdSync("mkdir -p ${safeArg(path)} && echo 1 || echo 0") == "1"
        } catch (e: ShellException) {
            false
        }
    }

    override fun renameTo(dest: String): Boolean {
        val s = svc
        if (s != null) {
            val ok = s.rename(path, dest)
            if (ok) {
                DirDeduper.invalidate(path)
                DirDeduper.invalidate(dest)
            }
            return ok
        }
        val cmd = "mv -f ${safeArg(path)} ${safeArg(dest)} && echo 1 || echo 0"
        return try {
            val ok = AdbShellPublic.doCmdSync(cmd) == "1"
            if (ok) {
                DirDeduper.invalidate(path)
                DirDeduper.invalidate(dest)
            }
            ok
        } catch (e: ShellException) {
            false
        }
    }

    fun clear(): Boolean {
        val s = svc
        if (s != null) return s.writeBytes(path, ByteArray(0))
        val cmd = "(echo -n > ${safeArg(path)}) && echo 1 || echo 0"
        return try {
            AdbShellPublic.doCmdSync(cmd) == "1"
        } catch (e: ShellException) {
            false
        }
    }
}

private fun FileEntry.toLintFileInfo(): LintFileInfo =
    LintFileInfo(
        name = name ?: "",
        size = size,
        lastModified = lastModified,
        isDirectory = type == TYPE_DIR,
        isFile = type == TYPE_FILE
    )
