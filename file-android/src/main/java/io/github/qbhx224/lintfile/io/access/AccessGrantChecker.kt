// LintFile â€?runtime grant checks for AccessRequirement.
package io.github.qbhx224.lintfile.io.access

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import io.github.qbhx224.lintfile.io.LintFileConfiguration
import io.github.qbhx224.lintfile.io.isInPersistedUriPermissions
import io.github.qbhx224.lintfile.io.uri

object AccessGrantChecker {

    fun isSatisfied(
        requirement: AccessRequirement,
        context: Context = LintFileConfiguration.instance.context,
        treePath: String? = null
    ): Boolean = when (requirement) {
        is AccessRequirement.None -> true

        is AccessRequirement.RuntimeStorage ->
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED

        is AccessRequirement.ManageStorage ->
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

        is AccessRequirement.ManageStorageInstallTime ->
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

        is AccessRequirement.SafGrant -> {
            val probePath = treePath ?: requirement.treeRootPath
            val treeUri = runCatching { probePath.uri(false) }.getOrNull()
            treeUri?.isInPersistedUriPermissions() == true
        }

        is AccessRequirement.Privileged -> false
    }
}
