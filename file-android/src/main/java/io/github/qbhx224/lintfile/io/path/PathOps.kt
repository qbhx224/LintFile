// LintFile �?zero-width disguise + path normalization (Android probe where needed).
package io.github.qbhx224.lintfile.io.path

import android.os.Build
import android.os.Environment
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal const val ZERO_WIDTH_JOINER = "\u200D"
internal const val ZERO_WIDTH_SPACE = "\u200B"
internal const val ZERO_WIDTH_NON_JOINER = "\u200C"

internal fun String.stripHiddenChar(): String =
    replace(ZERO_WIDTH_JOINER, "").replace(ZERO_WIDTH_SPACE, "").replace(ZERO_WIDTH_NON_JOINER, "")

internal fun String.escapeShellArg(): String = "'" + replace("'", "'\\''") + "'"

private val disguiseVariants = arrayOf(
    "Android$ZERO_WIDTH_JOINER",
    "Android$ZERO_WIDTH_SPACE",
    "A${ZERO_WIDTH_SPACE}ndroid",
    "A${ZERO_WIDTH_JOINER}ndroid",
    "A${ZERO_WIDTH_NON_JOINER}ndroid",
    "Android$ZERO_WIDTH_NON_JOINER"
)

/** 探测目标 -> 可用变体;按目标缓�?避免 data/ 层污染包名子树�?*/
private val disguiseVariantCache = ConcurrentHashMap<String, String>()

/** 锁定子树�?-> 真实路径可读写�?*/
internal val realAccessCache = ConcurrentHashMap<String, Boolean>()

internal fun String.disguisedWith(variant: String): String {
    val idx = indexOf("Android")
    if (idx < 0) return this
    return substring(0, idx) + variant + substring(idx + "Android".length)
}

internal fun findWorkingVariant(pure: String): String {
    if (pure.volumeRoot() == null) return ""
    val root = pure.lockedSubtreeRoot()
    val probeTarget: String = if (root != null) {
        root
    } else {
        val idx = pure.indexOf("/Android")
        if (idx < 0) return ""
        val base = pure.substring(0, idx + "/Android".length)
        when {
            pure == "$base/data" || pure.startsWith("$base/data/") -> "$base/data"
            pure == "$base/obb" || pure.startsWith("$base/obb/") -> "$base/obb"
            pure.startsWith("$base/data") || pure.startsWith("$base/obb") -> pure
            else -> "$base/data"
        }
    }
    disguiseVariantCache[probeTarget]?.let { return it }

    for (variant in disguiseVariants) {
        val f = File(probeTarget.disguisedWith(variant))
        val usable = if (root != null) {
            f.exists() && f.isDirectory && f.list() != null
        } else {
            if (probeTarget.endsWith("/data") || probeTarget.endsWith("/obb")) {
                f.list() != null || f.canRead()
            } else {
                f.canRead()
            }
        }
        if (usable) {
            disguiseVariantCache[probeTarget] = variant
            return variant
        }
    }
    return ""
}

internal fun String.pathNormalize(): String {
    val pure = stripHiddenChar()
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return pure
    if (!pure.isUnderAndroidDir()) return pure
    val variant = findWorkingVariant(pure)
    return if (variant.isEmpty()) pure else pure.disguisedWith(variant)
}

internal fun pathNormalizeForProbe(pure: String): String {
    val variant = findWorkingVariant(pure)
    return if (variant.isEmpty()) pure else pure.disguisedWith(variant)
}

/**
 * 锁定子树�?`/Android/data/<pkg>`(�?data 本身)�?`/Android/obb`�? * �?access.PathCategory 语义一致�? */
internal fun String.lockedSubtreeRoot(): String? {
    val androidIdx = indexOf("/Android")
    if (androidIdx < 0) return null
    val base = substring(0, androidIdx + "/Android".length)
    for (suffix in listOf("/data", "/obb")) {
        val subtree = base + suffix
        if (!startsWith("$subtree/") && this != subtree) continue
        if (suffix == "/obb") return subtree
        if (this == subtree) return subtree
        val rest = substring(subtree.length + 1)
        if (rest.isEmpty()) return subtree
        val first = rest.indexOf('/')
        return if (first < 0) "$subtree/$rest" else "$subtree/${rest.substring(0, first)}"
    }
    return null
}

internal fun canUseDisguisedSubtree(pure: String): Boolean =
    findWorkingVariant(pure).isNotEmpty()

internal fun canUseDisguisedPath(purePath: String): Boolean =
    canUseDisguisedSubtree(purePath)

internal fun String.isUnderAndroidDir(): Boolean {
    val pure = stripHiddenChar()
    val android = File(Environment.getExternalStorageDirectory(), "Android").absolutePath
    return pure.startsWith("$android/") || pure == android
}
