package io.github.qbhx224.lintfile.io

import android.os.Build
import io.github.qbhx224.lintfile.io.path.canUseDisguisedSubtree
import io.github.qbhx224.lintfile.io.path.isUnderAndroidDir
import io.github.qbhx224.lintfile.io.path.lockedSubtreeRoot
import io.github.qbhx224.lintfile.io.path.pathNormalize
import io.github.qbhx224.lintfile.io.path.pathNormalizeForProbe
import io.github.qbhx224.lintfile.io.path.realAccessCache
import io.github.qbhx224.lintfile.io.path.stripHiddenChar
import io.github.qbhx224.lintfile.io.isCoveredByGrantedSaf
import java.io.File

/** 路径处理兼容函数(公开 API)。 */
fun String.pathHandle(hide: Boolean = true): String =
    if (hide) pathNormalize() else stripHiddenChar()

/** 是否需要 SAF(公开 API)。 */
fun isSafDir(path: String): Boolean {
    val pure = path.stripHiddenChar()
    if (!pure.isUnderAndroidDir()) return false
    if (LintFileConfiguration.instance.useSaf && pure.lockedSubtreeRoot() == null) {
        return true
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    val disguiseWorks = runCatching {
        canUseDisguisedSubtree(pure) &&
                File(pathNormalizeForProbe(pure)).list() != null
    }.getOrDefault(false)
    if (disguiseWorks) return false
    if (pure.isCoveredByGrantedSaf()) return true
    val root = pure.lockedSubtreeRoot()
    return if (root != null) {
        val realOk = realAccessCache.computeIfAbsent(root) {
            File(it).canRead() && File(it).canWrite()
        }
        !realOk
    } else {
        val f = File(pure)
        !(f.canRead() && f.canWrite())
    }
}
