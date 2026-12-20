// LintFile ‚Ä?path root helpers (pure string, JVM-testable).
package io.github.qbhx224.lintfile.io.path

/** Âç∑Ê†π;Ëß?volumeRoot„Ä?*/
internal fun String.volumeRoot(): String? {
    val pure = stripHiddenChar()
    if (!pure.startsWith("/storage/")) return null
    val emulatedPrefix = "/storage/emulated/"
    if (pure.startsWith(emulatedPrefix)) {
        val rest = pure.substring(emulatedPrefix.length)
        val end = rest.indexOf('/')
        val userId = if (end < 0) rest else rest.substring(0, end)
        if (userId.isEmpty()) return null
        return emulatedPrefix + userId
    }
    val after = pure.substring("/storage/".length)
    if (after.isEmpty()) return null
    val end = after.indexOf('/')
    return if (end < 0) pure else "/storage/" + after.substring(0, end)
}

/** SAF ÊéàÊùÉÊ†?Ê†?ÁªùÂØπË∑ØÂæÑ„Ä?*/
internal fun String.authorityRootPath(): String {
    val pure = stripHiddenChar()
    val root = pure.volumeRoot() ?: return pure
    val dataMarker = "/Android/data/"
    val dataIdx = pure.indexOf(dataMarker)
    if (dataIdx >= 0) {
        val rest = pure.substring(dataIdx + dataMarker.length)
        if (rest.isNotEmpty()) {
            val pkg = rest.substringBefore('/')
            if (pkg.isNotEmpty()) {
                return pure.substring(0, dataIdx + dataMarker.length) + pkg
            }
        }
        val dataRoot = pure.substring(0, dataIdx) + "/Android/data"
        if (pure == dataRoot) return dataRoot
        if (pure.startsWith("$dataRoot/")) return dataRoot
    }
    val obbMarker = "/Android/obb"
    val obbIdx = pure.indexOf(obbMarker)
    if (obbIdx >= 0) {
        val after = pure.substring(obbIdx + obbMarker.length)
        if (after.isEmpty()) return pure.substring(0, obbIdx + obbMarker.length)
        if (after.startsWith("/")) return pure.substring(0, obbIdx + obbMarker.length)
    }
    val marker = "/Android"
    val androidIdx = pure.indexOf(marker)
    if (androidIdx >= 0) {
        val afterMarker = androidIdx + marker.length
        if (afterMarker < pure.length && pure[afterMarker] != '/') return root
        if (afterMarker >= pure.length || pure[afterMarker] != '/') {
            return pure.substring(0, afterMarker)
        }
        val compStart = afterMarker + 1
        if (compStart >= pure.length) return pure.substring(0, afterMarker)
        val compEnd = pure.indexOf('/', compStart)
        return if (compEnd < 0) pure else pure.substring(0, compEnd)
    }
    return root
}

internal fun String.primaryChildPath(): String {
    val pure = stripHiddenChar()
    val root = authorityRootPath()
    return when {
        pure == root -> ""
        pure.startsWith("$root/") -> pure.substring(root.length)
        else -> pure
    }
}
