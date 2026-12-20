// Modified from io.github.lumkit.io (LintFile, LGPL v2.1), original author: lumkit.
// Modified by qbhx224 on 2026-08-05. See README.md and NOTICE.
package io.github.qbhx224.lintfile.io.backend

import io.github.qbhx224.lintfile.io.path.stripHiddenChar
import io.github.qbhx224.lintfile.io.file

import io.github.qbhx224.lintfile.io.LintFile
import io.github.qbhx224.lintfile.io.LintFileInfo
import io.github.qbhx224.lintfile.io.batch.DirDeduper
import io.github.qbhx224.lintfile.io.file
import java.io.File

/**
 * java io file system
 */
class DefaultFile : LintFile {

    constructor(path: String): super(path)
    constructor(file: LintFile): super(file)
    constructor(file: LintFile, child: String): super(file, child)

    override fun exists(): Boolean = _file.exists()

    override fun getParent(): String = _file.parent ?: ""

    override fun getParentFile(): LintFile = file(getParent())

    override fun canRead(): Boolean = _file.canRead()

    override fun canWrite(): Boolean = _file.canWrite()

    override fun isDirectory(): Boolean = _file.isDirectory

    override fun isFile(): Boolean = _file.isFile

    override fun lastModified(): Long = _file.lastModified()

    override fun length(): Long = _file.length()

    override fun createNewFile(): Boolean = _file.createNewFile()

    override fun delete(): Boolean {
        val ok = _file.delete() || File(path.stripHiddenChar()).delete()
        if (ok) DirDeduper.invalidate(path)
        return ok
    }

    override fun deleteRecursively(): Boolean {
        val ok = _file.deleteRecursively() || File(path.stripHiddenChar()).deleteRecursively()
        if (ok) DirDeduper.invalidate(path)
        return ok
    }

    override fun list(): Array<String> = _file.list() ?: arrayOf()

    override fun list(filter: (String) -> Boolean): Array<String> =
        _file.list { _, name -> filter(name) } ?: arrayOf()

    /**
     * 子项必须�?[file] 工厂:
     * 列出 /Android/data 时父级可能是 DefaultFile(MES �?list 包名),
     * 若子项继�?new DefaultFile,锁定路径会绕�?Shizuku/SAF 后端选择,
     * 导致 isDirectory 失败(目录显示成文�?、list 为空�?
     */
    override fun listFiles(): Array<LintFile> =
        _file.listFiles()?.map { file(it.absolutePath) }?.toTypedArray() ?: arrayOf()

    override fun listFiles(filter: (LintFile) -> Boolean): Array<LintFile> {
        val all = listFiles()
        return all.filter { filter(it) }.toTypedArray()
    }

    override fun listFilesWithAttributes(): Array<LintFileInfo> =
        listFiles().map { f ->
            LintFileInfo(
                name = f.name,
                size = f.length(),
                lastModified = f.lastModified(),
                isDirectory = f.isDirectory(),
                isFile = f.isFile(),
            )
        }.toTypedArray()

    override fun mkdirs(): Boolean = DirDeduper.ensure(path) { _file.mkdirs() }

    override fun renameTo(dest: String): Boolean {
        val ok = _file.renameTo(File(dest)) ||
                File(path.stripHiddenChar()).renameTo(File(dest.stripHiddenChar()))
        if (ok) {
            DirDeduper.invalidate(path)
            DirDeduper.invalidate(dest)
        }
        return ok
    }

}
