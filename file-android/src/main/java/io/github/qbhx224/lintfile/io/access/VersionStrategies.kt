// LintFile v3 �?concrete per-API-level strategies.
package io.github.qbhx224.lintfile.io.access

// ===========================================================================
// API 24�?8 (Android 7.0�?.1)
// �?scoped storage:READ/WRITE_EXTERNAL_STORAGE 运行时权限即可访�?// 共享存储�?/Android/data�?Android/obb�?// ===========================================================================
internal class Api24Strategy : VersionStrategy {
    override val minSdk: Int = 24
    override val maxSdk: Int = 28

    override fun resolveSharedStorage(purePath: String): AccessRequirement =
        AccessRequirement.RuntimeStorage

    override fun resolveLockedSubtree(
        purePath: String,
        disguiseAvailable: Boolean,
        safAlreadyGranted: Boolean
    ): AccessRequirement = AccessRequirement.RuntimeStorage

    override fun safTreeRoot(purePath: String): String =
        PathCategory.lockedSubtreeRoot(purePath) ?: purePath
}

// ===========================================================================
// API 29 (Android 10)
// 引入 scoped storage,�?targetSdk�?9 且声�?requestLegacyExternalStorage
// 的宿主仍可走传统权限。本库按"传统权限"处理;是否 legacy 由宿�?manifest 决定�?// /Android/data 开始出�?FUSE 层访问限制的雏形,但尚不强�?SAF�?// ===========================================================================
internal class Api29Strategy : VersionStrategy {
    override val minSdk: Int = 29
    override val maxSdk: Int = 29

    override fun resolveSharedStorage(purePath: String): AccessRequirement =
        AccessRequirement.RuntimeStorage

    override fun resolveLockedSubtree(
        purePath: String,
        disguiseAvailable: Boolean,
        safAlreadyGranted: Boolean
    ): AccessRequirement = AccessRequirement.RuntimeStorage

    override fun safTreeRoot(purePath: String): String =
        PathCategory.lockedSubtreeRoot(purePath) ?: purePath
}

// ===========================================================================
// API 30�?2 (Android 11�?2)
// - 共享存储 �?MANAGE_EXTERNAL_STORAGE(All Files Access)
// - /Android/data�?Android/obb �?FUSE 拦截;首选零宽伪�?
//   不可用则 SAF 授权整层 Android/data(tree = Android/data)
// ===========================================================================
internal class Api30Strategy : VersionStrategy {
    override val minSdk: Int = 30
    override val maxSdk: Int = 32

    override fun resolveSharedStorage(purePath: String): AccessRequirement =
        AccessRequirement.ManageStorage

    override fun resolveLockedSubtree(
        purePath: String,
        disguiseAvailable: Boolean,
        safAlreadyGranted: Boolean
    ): AccessRequirement = when {
        safAlreadyGranted -> AccessRequirement.None
        disguiseAvailable -> AccessRequirement.None
        else -> AccessRequirement.SafGrant(safTreeRoot(purePath))
    }

    override fun safTreeRoot(purePath: String): String {
        // API 30�?2: 系统允许对整�?Android/data(�?obb)授权
        val locked = PathCategory.lockedSubtreeRoot(purePath) ?: purePath
        // 截到 data / obb 层本�?不带包名
        val androidIdx = purePath.indexOf("/Android")
        if (androidIdx >= 0) {
            val base = purePath.substring(0, androidIdx + "/Android".length)
            return when {
                purePath.startsWith("$base/data") -> "$base/data"
                purePath.startsWith("$base/obb") -> "$base/obb"
                else -> locked
            }
        }
        return locked
    }
}

// ===========================================================================
// API 33 (Android 13)
// - 共享存储 �?仍为 MANAGE_EXTERNAL_STORAGE(READ_MEDIA_* 不覆盖任意路�?
// - /Android/data�?Android/obb �?系统**不再允许**对整�?data/obb �?SAF 授权,
//   只能授权包名子目�?零宽伪装仍是首选旁�?// ===========================================================================
internal class Api33Strategy : VersionStrategy {
    override val minSdk: Int = 33
    override val maxSdk: Int = 33

    override fun resolveSharedStorage(purePath: String): AccessRequirement =
        AccessRequirement.ManageStorage

    override fun resolveLockedSubtree(
        purePath: String,
        disguiseAvailable: Boolean,
        safAlreadyGranted: Boolean
    ): AccessRequirement = when {
        safAlreadyGranted -> AccessRequirement.None
        disguiseAvailable -> AccessRequirement.None
        else -> AccessRequirement.SafGrant(safTreeRoot(purePath))
    }

    override fun safTreeRoot(purePath: String): String {
        // API 33+: 必须是包名子目录(�?obb 整层——obb 尚允�?
        val locked = PathCategory.lockedSubtreeRoot(purePath) ?: purePath
        return locked
    }
}

// ===========================================================================
// API 34�?5 (Android 14�?5)
// - SAF �?Android/data、Android/obb 的直授在后期版本/厂商 ROM 大面积失�?//   (点击授权只跳�?sdcard �? �?SAF 不再作为可靠通道
// - 首�?零宽伪装;不可�?�?特权通道(Stellar/Shizuku)
// - 共享存储仍为 MANAGE_EXTERNAL_STORAGE
// ===========================================================================
internal class Api34Strategy : VersionStrategy {
    override val minSdk: Int = 34
    override val maxSdk: Int = 35

    override fun resolveSharedStorage(purePath: String): AccessRequirement =
        AccessRequirement.ManageStorage

    override fun resolveLockedSubtree(
        purePath: String,
        disguiseAvailable: Boolean,
        safAlreadyGranted: Boolean
    ): AccessRequirement = when {
        safAlreadyGranted -> AccessRequirement.None
        disguiseAvailable -> AccessRequirement.None
        // 用户偏好:零宽 �?Stellar,**不自动弹 SAF**;包名/data 层统一特权通道
        else -> AccessRequirement.Privileged
    }

    override fun safTreeRoot(purePath: String): String =
        PathCategory.lockedSubtreeRoot(purePath) ?: purePath
}

// ===========================================================================
// API 36+ (Android 16+)
// - MANAGE_EXTERNAL_STORAGE 改为安装时授�?运行期跳设置页无�?// - 部分设备 FUSE 已修补零宽归一�?�?零宽不可假设可用
// - 可靠路径:特权通道;零宽可用时仍可零�?已有 SAF 授权继续�?// ===========================================================================
internal class Api36Strategy : VersionStrategy {
    override val minSdk: Int = 36
    override val maxSdk: Int = Int.MAX_VALUE

    override fun resolveSharedStorage(purePath: String): AccessRequirement =
        AccessRequirement.ManageStorageInstallTime

    override fun resolveLockedSubtree(
        purePath: String,
        disguiseAvailable: Boolean,
        safAlreadyGranted: Boolean
    ): AccessRequirement = when {
        safAlreadyGranted -> AccessRequirement.None
        disguiseAvailable -> AccessRequirement.None
        // 零宽优先,其次 Stellar;不自动弹 SAF(调用方仍可手�?requestAccessPermission)
        else -> AccessRequirement.Privileged
    }

    override fun safTreeRoot(purePath: String): String =
        PathCategory.lockedSubtreeRoot(purePath) ?: purePath
}
