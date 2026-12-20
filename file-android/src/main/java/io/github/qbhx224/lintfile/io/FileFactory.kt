package io.github.qbhx224.lintfile.io

import io.github.qbhx224.lintfile.io.backend.BackendRouter
import io.github.qbhx224.lintfile.io.backend.ShizukuFile
import io.github.qbhx224.lintfile.io.data.IoModel
import java.io.File

/**
 * 创建通用 LintFile（SHIZUKU 模式强制使用 [ShizukuFile]，NORMAL 走 [BackendRouter]）。
 * 需要多配置隔离时请使用 `LintFileConfiguration.instance.scope().file(...)`。
 */
fun file(path: String): LintFile =
    when (LintFileConfiguration.instance.ioMode) {
        IoModel.SHIZUKU -> ShizukuFile(path)
        else -> BackendRouter.create(path)
    }

fun file(file: LintFile): LintFile = file(file.path)

fun file(dir: LintFile, child: String): LintFile = file(File(dir.path, child).absolutePath)
