// LintFile �?SAF DocumentsProvider URIs + persisted grant helpers.
package io.github.qbhx224.lintfile.io

import io.github.qbhx224.lintfile.io.path.volumeRoot

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import io.github.qbhx224.lintfile.io.LintFileConfiguration
import io.github.qbhx224.lintfile.io.access.AccessResolver
import io.github.qbhx224.lintfile.io.path.authorityRootPath
import io.github.qbhx224.lintfile.io.path.pathNormalize
import io.github.qbhx224.lintfile.io.path.stripHiddenChar
import java.io.File

internal val androidPath: String = File(Environment.getExternalStorageDirectory(), "/Android").absolutePath

internal fun String.folderId(hide: Boolean = true): String {
    val pure = stripHiddenChar()
    val root = pure.volumeRoot()
        ?: throw RuntimeException("Invalid path! Please ensure the path is under /storage.")
    val relative = pure.substring(root.length).trimStart('/')
    val prefix = if (root == Environment.getExternalStorageDirectory().absolutePath) {
        "primary"
    } else {
        root.substringAfterLast('/')
    }
    return "$prefix:${if (hide) relative.pathNormalize() else relative.stripHiddenChar()}"
}

fun String.uri(hide: Boolean = true): Uri =
    Uri.Builder()
        .scheme("content")
        .authority("com.android.externalstorage.documents")
        .appendPath("tree")
        .appendPath(this.folderId(hide))
        .build()

fun String.documentUri(hide: Boolean = true): Uri =
    Uri.Builder()
        .scheme("content")
        .authority("com.android.externalstorage.documents")
        .appendPath("tree")
        .appendPath(this.folderId(hide))
        .appendPath("document")
        .appendPath(this.folderId(hide))
        .build()

fun String.getPrivateRootPath(): String = authorityRootPath()

fun String.documentUriForPermissions(hide: Boolean = true): Uri {
    val pure = stripHiddenChar()
    val rootPath = runCatching {
        AccessResolver.safTreeRoot(purePath = pure, sdkInt = Build.VERSION.SDK_INT)
    }.getOrNull() ?: authorityRootPath()
    return Uri.Builder()
        .scheme("content")
        .authority("com.android.externalstorage.documents")
        .appendPath("tree")
        .appendPath(rootPath.folderId(hide))
        .appendPath("document")
        .appendPath(rootPath.folderId(hide))
        .build()
}

internal fun LintFileConfiguration.grantedRootPath(): String? =
    safTreeUri?.absolutePath()

/** SAF 持久化授权是否真正覆盖本路径(前缀匹配,不看 useSaf 全局开�?�?*/
internal fun String.isCoveredByGrantedSaf(configuration: LintFileConfiguration = LintFileConfiguration.instance): Boolean {
    val pure = stripHiddenChar()
    val byPersisted = runCatching { pure.uri(false).isInPersistedUriPermissions() }
        .getOrDefault(false)
    if (byPersisted) return true
    val root = configuration.grantedRootPath()?.stripHiddenChar()
        ?: return false
    return pure == root || pure.startsWith("$root/")
}

fun String.documentReallyUri(hide: Boolean = false): Uri {
    val grantedRoot = LintFileConfiguration.instance.grantedRootPath()
    val treeDocId = (grantedRoot ?: authorityRootPath()).folderId(false)
    val docId = folderId(hide)
    return Uri.Builder()
        .scheme("content")
        .authority("com.android.externalstorage.documents")
        .appendPath("tree")
        .appendPath(treeDocId)
        .appendPath("document")
        .appendPath(docId)
        .build()
}

fun String.documentFileUri(tree: Boolean = true, hide: Boolean = true): Uri =
    DocumentsContract.buildTreeDocumentUri(
        "com.android.externalstorage.documents",
        this.folderId(hide)
    )

fun Activity.requestAccessPermission(requestCode: Int, path: String) {
    requestAccessPermission(requestCode, path, treeRootOverride = null)
}

fun Activity.requestAccessPermission(requestCode: Int, path: String, treeRootOverride: String?) {
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
    intent.setFlags(
        Intent.FLAG_GRANT_READ_URI_PERMISSION
                or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
    )
    val uri = if (treeRootOverride != null) {
        Uri.Builder()
            .scheme("content")
            .authority("com.android.externalstorage.documents")
            .appendPath("tree").appendPath(treeRootOverride.folderId(false))
            .appendPath("document").appendPath(treeRootOverride.folderId(false))
            .build()
    } else {
        path.documentUriForPermissions()
    }
    intent.putExtra("android.provider.extra.INITIAL_URI", uri)
    intent.putExtra("pn", LintFileConfiguration.instance.context.packageName)
    startActivityForResult(intent, requestCode)
}

@SuppressLint("WrongConstant")
fun Activity.takePersistableUriPermission(
    yourCode: Int,
    requestCode: Int,
    resultCode: Int,
    data: Intent?
) {
    if (resultCode == Activity.RESULT_OK && yourCode == requestCode && data != null) {
        data.data?.let {
            contentResolver.takePersistableUriPermission(
                it, data.flags and (
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
            )
            LintFileConfiguration.instance.safTreeUri = it
            LintFileConfiguration.instance.useSaf = true
        }
    }
}

fun Uri.isInPersistedUriPermissions(): Boolean {
    val mine = toString().replace("%E2%80%8D", "")
    val mineDoc = mine.substringAfterLast("/document/", mine.substringAfterLast("/tree/", ""))
    return LintFileConfiguration.instance.context.contentResolver.persistedUriPermissions.any { perm ->
        val theirs = perm.uri.toString().replace("%E2%80%8D", "")
        val theirDoc = theirs.substringAfterLast("/document/", theirs.substringAfterLast("/tree/", ""))
        (mineDoc == theirDoc || mineDoc.startsWith("$theirDoc%2F") || mineDoc.startsWith("$theirDoc/")) && (perm.isReadPermission || perm.isWritePermission)
    }
}

fun Uri.absolutePath(): String {
    val decode = Uri.decode(toString())
    val docId = decode.substringAfterLast("/document/", decode.substringAfterLast("/tree/", ""))
    val colon = docId.indexOf(':')
    if (colon <= 0) return decode
    val volumeId = docId.substring(0, colon)
    val relative = docId.substring(colon + 1)
    val root = if (volumeId == "primary") {
        Environment.getExternalStorageDirectory().absolutePath
    } else {
        File(Environment.getExternalStorageDirectory().parentFile, volumeId).absolutePath
    }
    return File(root, relative).absolutePath
}

