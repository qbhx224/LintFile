// LintFile v3 �?per-API-level access strategy.
package io.github.qbhx224.lintfile.io.access

/**
 * 单个 API 级别(或版本区�?的授权策略�? *
 * 实现类只�?*纯计�?*:给定已剥离零宽字符的真实路径,
 * 返回该版本下访问此路径所需满足�?[AccessRequirement] 形�?
 * 以及 SAF 场景应使用的授权树根。不做任�?Context / 权限 API 调用,
 * 因此可以脱离设备做单元测试�? *
 * 版本区间与策略选择�?[VersionStrategies.forSdkInt]�? */
internal interface VersionStrategy {

    /** 当前策略覆盖�?SDK 区间下界(�?�?*/
    val minSdk: Int

    /** 当前策略覆盖�?SDK 区间上界(�?;`Int.MAX_VALUE` 表示无上界�?*/
    val maxSdk: Int

    /**
     * 解析**�?* /Android/data�?Android/obb 锁定子树下的
     * 共享存储路径需要什么授权�?     *
     * @param purePath �?stripHiddenChar 的绝对路�?     */
    fun resolveSharedStorage(purePath: String): AccessRequirement

    /**
     * 解析 /Android/data/<pkg> �?/Android/obb 锁定子树路径需要什么授权�?     *
     * 各版本差异核�?
     * - API 24�?9: �?scoped storage,走共享存储同一策略
     * - API 30�?2: �?SAF 授权整层 Android/data;也可零宽绕过
     * - API 33:    只能 SAF 授权包名子目�?零宽仍是首�?     * - API 34+:   SAF 直授 data/obb 大量失效,优先零宽或特权通道
     * - API 36:    零宽部分设备被修�?特权通道最�?     *
     * @param purePath �?stripHiddenChar 的绝对路�?     * @param disguiseAvailable 当前设备零宽伪装探测是否可用
     * @param safAlreadyGranted 是否已持有覆盖该路径�?SAF 持久化授�?     */
    fun resolveLockedSubtree(
        purePath: String,
        disguiseAvailable: Boolean,
        safAlreadyGranted: Boolean
    ): AccessRequirement

    /**
     * 返回 SAF 授权选择器应定位的授权树根绝对路径�?     *
     * - API 30�?2: `/�?Android/data`(整层)
     * - API 33+:   `/�?Android/data/<目标包名>`(子目�?目标�?obb 则为 `/�?Android/obb`)
     * - 更低版本:  通常不需�?SAF,返回锁定子树根即�?     *
     * @param purePath �?stripHiddenChar 的目标绝对路�?     */
    fun safTreeRoot(purePath: String): String
}

/** �?SDK_INT 选择策略;区间�?[VersionStrategy.minSdk] 升序匹配第一个命中项�?*/
internal object VersionStrategies {

    private val all: List<VersionStrategy> = listOf(
        Api24Strategy(),   // 24�?8
        Api29Strategy(),   // 29
        Api30Strategy(),   // 30�?2
        Api33Strategy(),   // 33
        Api34Strategy(),   // 34�?5
        Api36Strategy()    // 36+
    )

    fun forSdkInt(sdkInt: Int): VersionStrategy =
        all.firstOrNull { sdkInt in it.minSdk..it.maxSdk }
            ?: all.last()  // 超出已知区间的未来版�?落到最新策�?
    /** 便于测试注入自定义序列�?*/
    fun forSdkInt(sdkInt: Int, strategies: List<VersionStrategy>): VersionStrategy =
        strategies.firstOrNull { sdkInt in it.minSdk..it.maxSdk }
            ?: strategies.last()
}

// ---------------------------------------------------------------------------
// 共享路径工具(纯函�?策略实现共用)
// ---------------------------------------------------------------------------

internal object PathCategory {

    /**
     * 定位锁定子树�?
     * - `/Android/data/<pkg>`(含仅�?data 本身)
     * - `/Android/obb`(整层)
     * 非锁定区域返�?null�?     *
     * �?io.kt �?lockedSubtreeRoot 语义一�?独立出来�?access 包使�?
     * 避免 access 依赖 io 包的 internal 可见性绕圈�?     */
    fun lockedSubtreeRoot(purePath: String): String? {
        val androidIdx = purePath.indexOf("/Android")
        if (androidIdx < 0) return null
        val base = purePath.substring(0, androidIdx + "/Android".length)
        for (suffix in listOf("/data", "/obb")) {
            val subtree = base + suffix
            if (!purePath.startsWith("$subtree/") && purePath != subtree) continue
            if (suffix == "/obb") return subtree
            if (purePath == subtree) return subtree
            val rest = purePath.substring(subtree.length + 1)
            if (rest.isEmpty()) return subtree
            val first = rest.indexOf('/')
            return if (first < 0) "$subtree/$rest" else "$subtree/${rest.substring(0, first)}"
        }
        return null
    }

    /**
     * 提取锁定子树内的目标包名(�?obb 层返�?null)�?     * 例如 `/�?Android/data/com.foo.bar/files` �?`com.foo.bar`�?     */
    fun packageInLockedSubtree(purePath: String): String? {
        val root = lockedSubtreeRoot(purePath) ?: return null
        if (root.endsWith("/obb") || root.endsWith("/data")) return null
        return root.substringAfterLast('/')
    }

    /** 是否位于外部存储 /Android 子树下。由调用方传�?androidDir 前缀以避免依�?Environment�?*/
    fun isUnderAndroid(purePath: String, androidDir: String): Boolean =
        purePath.startsWith("$androidDir/") || purePath == androidDir
}
