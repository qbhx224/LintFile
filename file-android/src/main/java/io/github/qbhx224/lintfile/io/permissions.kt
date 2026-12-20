package io.github.qbhx224.lintfile.io

import android.content.Context
import android.os.Build
import io.github.qbhx224.lintfile.io.access.AccessGrantChecker
import io.github.qbhx224.lintfile.io.access.AccessRequirement
import io.github.qbhx224.lintfile.io.access.AccessResolver
import io.github.qbhx224.lintfile.io.access.IoModelParam
import io.github.qbhx224.lintfile.io.data.IoModel
import io.github.qbhx224.lintfile.io.data.PermissionType
import io.github.qbhx224.lintfile.io.path.canUseDisguisedPath
import io.github.qbhx224.lintfile.io.path.isUnderAndroidDir
import io.github.qbhx224.lintfile.io.path.lockedSubtreeRoot
import io.github.qbhx224.lintfile.io.path.stripHiddenChar
import io.github.qbhx224.lintfile.io.shell.ShizukuUtil
import roro.stellar.Stellar

internal fun LintFile.isAppSpecificDir(): Boolean {
    val context = LintFileConfiguration.instance.context
    val pure = path.stripHiddenChar()
    return listOf(
        context.filesDir.absolutePath,
        context.cacheDir.absolutePath,
        context.getExternalFilesDir(null)?.absolutePath,
        context.externalCacheDir?.absolutePath,
    ).filterNotNull().any { pure.startsWith(it) }
}

private fun AccessRequirement.toPermissionType(safTreeRoot: String? = null): PermissionType =
    when (this) {
        is AccessRequirement.None ->
            error("None requirement should not trigger permission request")
        is AccessRequirement.RuntimeStorage -> PermissionType.EXTERNAL_STORAGE
        is AccessRequirement.ManageStorage -> PermissionType.MANAGE_STORAGE
        is AccessRequirement.ManageStorageInstallTime -> PermissionType.MANAGE_STORAGE_INSTALL_TIME
        is AccessRequirement.SafGrant -> PermissionType.STORAGE_ACCESS_FRAMEWORK.apply {
            this.safTreeRoot = treeRootPath
        }
        is AccessRequirement.Privileged -> PermissionType.SHIZUKU
    }

fun LintFile.use(
    onRequestPermission: (PermissionType) -> Unit = {},
    granted: LintFile.() -> Unit
) {
    val instance = LintFileConfiguration.instance
    val context = instance.context
    val purePath = path.stripHiddenChar()

    if (instance.ioMode == IoModel.SHIZUKU) {
        if (ShizukuUtil.checkPermission() && Stellar.pingBinder()) {
            granted()
        } else {
            onRequestPermission(PermissionType.SHIZUKU)
        }
        return
    }

    val isAppPrivate = isAppSpecificDir()
    val lockedRoot = purePath.lockedSubtreeRoot()
    val needsProbe = !isAppPrivate && purePath.isUnderAndroidDir()
    val disguiseAvailable = needsProbe && canUseDisguisedPath(purePath)
    val safGranted = needsProbe && purePath.isCoveredByGrantedSaf()

    if (lockedRoot != null && !disguiseAvailable && !safGranted) {
        val stellarReady = try {
            Stellar.pingBinder() && ShizukuUtil.checkPermission()
        } catch (t: Throwable) {
            false
        }
        if (stellarReady) {
            granted()
            return
        }
    }

    val requirement = AccessResolver.resolve(
        purePath = purePath,
        sdkInt = Build.VERSION.SDK_INT,
        isAppPrivate = isAppPrivate,
        ioModel = when (instance.ioMode) {
            IoModel.SHIZUKU -> IoModelParam.SHIZUKU
            else -> IoModelParam.NORMAL
        },
        disguiseAvailable = disguiseAvailable,
        safAlreadyGranted = safGranted
    )

    when (requirement) {
        is AccessRequirement.None -> granted()

        is AccessRequirement.Privileged -> {
            if (ShizukuUtil.checkPermission() && Stellar.pingBinder()) {
                granted()
            } else {
                onRequestPermission(PermissionType.SHIZUKU)
            }
        }

        else -> {
            val treeForCheck = (requirement as? AccessRequirement.SafGrant)?.treeRootPath
            if (AccessGrantChecker.isSatisfied(requirement, context, treeForCheck)) {
                granted()
            } else {
                onRequestPermission(requirement.toPermissionType(treeForCheck))
            }
        }
    }
}
