package io.github.qbhx224.lintfile.io.backend

import android.os.Build
import io.github.qbhx224.lintfile.io.LintFile
import io.github.qbhx224.lintfile.io.LintFileConfiguration
import io.github.qbhx224.lintfile.io.path.canUseDisguisedPath
import io.github.qbhx224.lintfile.io.path.isUnderAndroidDir
import io.github.qbhx224.lintfile.io.path.lockedSubtreeRoot
import io.github.qbhx224.lintfile.io.path.pathNormalizeForProbe
import io.github.qbhx224.lintfile.io.path.stripHiddenChar
import io.github.qbhx224.lintfile.io.isCoveredByGrantedSaf
import java.io.File

object BackendRouter {
    fun create(path: String, configuration: LintFileConfiguration = LintFileConfiguration.instance): LintFile {
        val pure = path.stripHiddenChar()
        if (pure.isUnderAndroidDir() && pure.lockedSubtreeRoot() != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        ) {
            val disguiseWorks = runCatching {
                canUseDisguisedPath(pure) && File(pathNormalizeForProbe(pure)).list() != null
            }.getOrDefault(false)
            if (disguiseWorks) return DefaultFile(path)
            if (pure.isCoveredByGrantedSaf(configuration)) return StorageAccessFrameworkFile(path)
            if (stellarReady()) return ShizukuFile(path)
            return StorageAccessFrameworkFile(path)
        }
        return if (needsSaf(path, configuration)) StorageAccessFrameworkFile(path) else DefaultFile(path)
    }

    private fun needsSaf(path: String, configuration: LintFileConfiguration): Boolean {
        val pure = path.stripHiddenChar()
        if (!pure.isUnderAndroidDir()) return false
        if (configuration.useSaf && pure.lockedSubtreeRoot() == null) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val disguiseWorks = runCatching {
            canUseDisguisedPath(pure) && File(pathNormalizeForProbe(pure)).list() != null
        }.getOrDefault(false)
        if (disguiseWorks) return false
        if (pure.isCoveredByGrantedSaf(configuration)) return true
        val root = pure.lockedSubtreeRoot()
        return if (root != null) !(File(root).canRead() && File(root).canWrite())
        else !(File(pure).canRead() && File(pure).canWrite())
    }

    internal fun stellarReady(): Boolean = try {
        roro.stellar.Stellar.pingBinder() &&
            io.github.qbhx224.lintfile.io.shell.ShizukuUtil.checkPermission()
    } catch (t: Throwable) {
        false
    }
}
