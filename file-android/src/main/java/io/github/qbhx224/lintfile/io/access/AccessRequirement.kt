// LintFile v3 �?unified access requirement model.
package io.github.qbhx224.lintfile.io.access

/**
 * 访问某路径所需的权�?授权形态�? *
 * �?[AccessResolver.resolve] 根据路径 + 当前 API 级别纯计算得�?
 * 不做运行时权限检�?检查逻辑�?[io.github.qbhx224.lintfile.io.use] 中完成�? */
sealed class AccessRequirement {

    /** 无需任何存储权限(应用专属目录�?�?*/
    data object None : AccessRequirement()

    /**
     * 传统运行时读写权�?`READ/WRITE_EXTERNAL_STORAGE`�?     * �?API 24�?9 有效;API 30+ 该权限对共享存储不再授予写权限�?     */
    data object RuntimeStorage : AccessRequirement()

    /**
     * "所有文件访问权�? `MANAGE_EXTERNAL_STORAGE`�?     * API 30�?5 可通过设置页运行时授予�?     */
    data object ManageStorage : AccessRequirement()

    /**
     * Android 16 (API 36)+ 的所有文件访问权�?
     * 改为安装时授�?运行期跳转设置页不再生效�?     * 调用方应引导用户在系统设�?应用商店侧完成授�?或改�?[Privileged] 通道�?     */
    data object ManageStorageInstallTime : AccessRequirement()

    /**
     * 需�?SAF (Storage Access Framework) �?[treeRootPath] 子树的持久化授权�?     *
     * [treeRootPath] 是授权树的绝对路�?�?`/storage/emulated/0/Android/data/<pkg>`),
     * 按当�?API 级别的规则选取——API 30�?2 可整�?`Android/data`,
     * API 33+ 只能到包名子目录�?     */
    data class SafGrant(val treeRootPath: String) : AccessRequirement()

    /**
     * 需要特权通道(Stellar/Shizuku 用户服务�?shell)�?     * �?[io.github.qbhx224.lintfile.io.data.IoModel.SHIZUKU] 模式触发,
     * �?NORMAL 模式下其他通道全部不可用时的最终兜底�?     */
    data object Privileged : AccessRequirement()

    /** 是否已经满足(�?use() 分支判断,不发起请�?�?*/
    fun isSatisfied(): Boolean = this is None
}
