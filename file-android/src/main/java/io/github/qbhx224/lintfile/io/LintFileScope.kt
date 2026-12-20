package io.github.qbhx224.lintfile.io

import io.github.qbhx224.lintfile.io.backend.BackendRouter
import io.github.qbhx224.lintfile.io.backend.ShizukuFile
import io.github.qbhx224.lintfile.io.data.IoModel
import java.io.File

/** Instance-scoped entry point for file operations. */
class LintFileScope internal constructor(
    private val configuration: LintFileConfiguration,
    private val fileFactory: ((String) -> LintFile)? = null,
) {
    fun file(path: String): LintFile = fileFactory?.invoke(path) ?: when (configuration.ioMode) {
        IoModel.SHIZUKU -> ShizukuFile(path)
        else -> BackendRouter.create(path, configuration)
    }

    fun file(parent: LintFile, child: String): LintFile =
        file(File(parent.path, child).absolutePath)

    fun batchStat(paths: List<String>): Map<String, LintFileInfo?> {
        if (paths.isEmpty()) return emptyMap()
        return paths.associateWith { p ->
            val f = file(p)
            if (f.exists()) {
                LintFileInfo(f.name, f.length(), f.lastModified(), f.isDirectory(), f.isFile())
            } else {
                null
            }
        }
    }
}