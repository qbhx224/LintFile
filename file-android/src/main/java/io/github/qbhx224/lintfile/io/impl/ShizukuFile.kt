// Modified from io.github.lumkit.io (LintFile, LGPL v2.1), original author: lumkit.
// Modified by qbhx224 on 2026-08-05. See README.md and NOTICE.
package io.github.qbhx224.lintfile.io.impl

import io.github.qbhx224.lintfile.io.LintFile
import io.github.qbhx224.lintfile.io.LintFileInfo
import io.github.qbhx224.lintfile.io.escapeShellArg
import io.github.qbhx224.lintfile.io.parseLsLaOutput
import io.github.qbhx224.lintfile.io.parseLsOutput
import io.github.qbhx224.lintfile.io.parseStatSecondsToMillis
import io.github.qbhx224.lintfile.io.parseStatSize
import io.github.qbhx224.lintfile.io.service.FileEntry
import io.github.qbhx224.lintfile.io.service.FileServiceHolder
import io.github.qbhx224.lintfile.io.service.IFileService
import io.github.qbhx224.lintfile.io.service.TYPE_DIR
import io.github.qbhx224.lintfile.io.service.TYPE_FILE
import io.github.qbhx224.lintfile.io.shell.AdbShellPublic
import io.github.qbhx224.lintfile.io.shell.ShellException
import io.github.qbhx224.lintfile.io.stripHiddenChar
import java.io.File

/**
 * 构建与 java.io.File.delete() 语义一致的删除命令:
 * 仅删除文件或空目录;目录非空或路径不存在时返回失败。
 * 严禁使用 rm -rf(会递归清空整个目录树,造成数据丢失)。
 */
internal fun buildDeleteCommand(path: String): String {
    val arg = path.escapeShellArg()
    return "[ -e $arg ] && (rm -f $arg || rmdir $arg) && echo 1 || echo 0"
}

/**
 * 构建递归删除命令:删除文件或整个目录树。
 * 与 [buildDeleteCommand] 不同,这是显式的递归删除 API,请谨慎调用。
 */
internal fun buildDeleteRecursivelyCommand(path: String): String {
    val arg = path.escapeShellArg()
    return "[ -e $arg ] && rm -rf $arg && echo 1 || echo 0"
}

/**
 * Shizuku 文件实现。
 *
 * 优先走 AIDL 用户服务([FileServiceHolder])——一次 binder 直达文件系统,
 * 无 shell 进程与全局锁开销;服务不可用(Shizuku 未运行/未授权/启动失败)
 * 时自动降级为 shell 命令方案,功能不丢失。
 *
 * 路径原样传入(含零宽伪装字符),服务端与 shell 均不得剥离。
 */
class ShizukuFile : LintFile {

    constructor(path: String) : super(path)
    constructor(file: LintFile) : super(file)
    constructor(file: LintFile, child: String) : super(file, child)

    // 注意:不能 stripHiddenChar!零宽连接符路径是绕过 FUSE 对 /Android/data
    // 拦截的关键(FUSE 按路径拦截,shell 同样被拦),剥掉后受限目录将无法访问。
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
        if (s != null) return s.delete(path)
        return try {
            AdbShellPublic.doCmdSync(buildDeleteCommand(path)) == "1"
        } catch (e: ShellException) {
            false
        }
    }

    override fun deleteRecursively(): Boolean {
        val s = svc
        if (s != null) return s.deleteRecursively(path)
        return try {
            AdbShellPublic.doCmdSync(buildDeleteRecursivelyCommand(path)) == "1"
        } catch (e: ShellException) {
            false
        }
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

    override fun listFiles(): Array<LintFile> = list().map { ShizukuFile(File(path.stripHiddenChar(), it).absolutePath) }.toTypedArray()

    override fun listFiles(filter: (LintFile) -> Boolean): Array<LintFile> = listFiles().filter { filter(it) }.toTypedArray()

    override fun listFilesWithAttributes(): Array<LintFileInfo> {
        val s = svc
        if (s != null) {
            if (!isDirectory()) return arrayOf()
            // 一次 binder 调用返回整目录条目属性
            return s.listDir(path)
                ?.map { it.toLintFileInfo() }
                ?.toTypedArray() ?: arrayOf()
        }
        if (!isDirectory())
            return arrayOf()
        // 一次 shell 调用返回整目录条目,避免逐文件 stat 的串行往返
        return try {
            AdbShellPublic.doCmdSync("ls -la ${safeArg(path)}").parseLsLaOutput()
        } catch (e: ShellException) {
            arrayOf()
        }
    }

    override fun mkdirs(): Boolean {
        val s = svc
        if (s != null) return s.mkdirs(path)
        return try {
            AdbShellPublic.doCmdSync("mkdir -p ${safeArg(path)} && echo 1 || echo 0") == "1"
        } catch (e: ShellException) {
            false
        }
    }

    override fun renameTo(dest: String): Boolean {
        val s = svc
        if (s != null) return s.rename(path, dest)
        val cmd = "mv -f ${safeArg(path)} ${safeArg(dest)} && echo 1 || echo 0"
        return try {
            AdbShellPublic.doCmdSync(cmd) == "1"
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
