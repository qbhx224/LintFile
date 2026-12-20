// LintFile v3 �?pure access requirement resolver.
package io.github.qbhx224.lintfile.io.access

/**
 * 授权需求解析器:路径 + API 级别 �?[AccessRequirement]�? *
 * 设计原则:
 * 1. **纯函�?* �?不触�?Context、权�?API、文件系统副作用;
 *    探测类输�?disguiseAvailable / safAlreadyGranted)由调用方注入�? * 2. **版本策略外置** �?�?API 级别差异收敛�?[VersionStrategy] 实现,
 *    新增版本只需加一个策略类�? * 3. **与运行时检查解�?* �?resolve 只回�?需要什�?,
 *    "是否已满�?�?[io.github.qbhx224.lintfile.io.use] 结合
 *    [AccessGrantChecker] 完成�? *
 * 典型调用:
 * ```kotlin
 * val req = AccessResolver.resolve(
 *     purePath = "/storage/emulated/0/Android/data/com.foo/files",
 *     sdkInt = Build.VERSION.SDK_INT,
 *     isAppPrivate = false,
 *     ioModel = IoModel.NORMAL,
 *     disguiseAvailable = canUseDisguisedSubtree(...),
 *     safAlreadyGranted = uri.isInPersistedUriPermissions()
 * )
 * ```
 */
object AccessResolver {

    /**
     * 解析访问 [purePath] 所需的授权形态�?     *
     * @param purePath �?stripHiddenChar 的绝对路�?     * @param sdkInt 当前 [android.os.Build.VERSION.SDK_INT]
     * @param isAppPrivate 路径是否属于应用专属目录(filesDir / cacheDir /
     *        getExternalFilesDir / externalCacheDir 及其子路�?
     * @param ioModel 当前 IO 模式;[io.github.qbhx224.lintfile.io.data.IoModel.SHIZUKU]
     *        时直接返�?[AccessRequirement.Privileged],不再走版本策�?     * @param disguiseAvailable 当前设备零宽伪装旁路是否探测可用
     * @param safAlreadyGranted 是否已持有覆盖该路径�?SAF 持久化授�?     */
    fun resolve(
        purePath: String,
        sdkInt: Int,
        isAppPrivate: Boolean,
        ioModel: IoModelParam,
        disguiseAvailable: Boolean = false,
        safAlreadyGranted: Boolean = false
    ): AccessRequirement = resolve(
        purePath = purePath,
        sdkInt = sdkInt,
        isAppPrivate = isAppPrivate,
        ioModel = ioModel,
        disguiseAvailable = disguiseAvailable,
        safAlreadyGranted = safAlreadyGranted,
        strategies = null as List<VersionStrategy>?
    )

    /** 测试注入�?指定策略序列替代�?sdkInt 自动选择�?*/
    internal fun resolve(
        purePath: String,
        sdkInt: Int,
        isAppPrivate: Boolean,
        ioModel: IoModelParam,
        disguiseAvailable: Boolean,
        safAlreadyGranted: Boolean,
        strategies: List<VersionStrategy>?
    ): AccessRequirement {
        // 特权模式:版本策略无关
        if (ioModel == IoModelParam.SHIZUKU) return AccessRequirement.Privileged

        // 应用专属目录:永远无需存储权限
        if (isAppPrivate) return AccessRequirement.None

        val strategy = if (strategies != null) {
            VersionStrategies.forSdkInt(sdkInt, strategies)
        } else {
            VersionStrategies.forSdkInt(sdkInt)
        }

        val locked = PathCategory.lockedSubtreeRoot(purePath)
        return if (locked != null) {
            strategy.resolveLockedSubtree(purePath, disguiseAvailable, safAlreadyGranted)
        } else {
            strategy.resolveSharedStorage(purePath)
        }
    }

    /**
     * 返回 SAF 授权树根绝对路径(仅当 resolve 结果�?[AccessRequirement.SafGrant]
     * 时有意义;其他情况下也可用于预计算 INITIAL_URI)�?     */
    fun safTreeRoot(
        purePath: String,
        sdkInt: Int
    ): String = safTreeRoot(purePath, sdkInt, strategies = null)

    /** 测试注入用�?*/
    internal fun safTreeRoot(
        purePath: String,
        sdkInt: Int,
        strategies: List<VersionStrategy>?
    ): String {
        val strategy = if (strategies != null) {
            VersionStrategies.forSdkInt(sdkInt, strategies)
        } else {
            VersionStrategies.forSdkInt(sdkInt)
        }
        return strategy.safTreeRoot(purePath)
    }
}

/**
 * IO 模式(�?[io.github.qbhx224.lintfile.io.data.IoModel] 值域对齐,
 * 但不直接依赖该枚�?便于 access 包在�?Android 依赖的单元测试中使用)�? */
enum class IoModelParam {
    NORMAL, SHIZUKU
}
