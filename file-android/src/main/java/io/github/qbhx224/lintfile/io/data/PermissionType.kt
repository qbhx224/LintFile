// Modified from io.github.lumkit.io (LintFile, LGPL v2.1), original author: lumkit.
// Modified by qbhx224 on 2026-08-05. See README.md and NOTICE.
package io.github.qbhx224.lintfile.io.data

/**
 * 权限请求类型:�?[io.github.qbhx224.lintfile.io.use] �? * [io.github.qbhx224.lintfile.io.access.AccessRequirement] 未满足时回调�? *
 * �?v2 的兼�?
 * - `EXTERNAL_STORAGE` / `MANAGE_STORAGE` / `STORAGE_ACCESS_FRAMEWORK` / `SHIZUKU` 语义不变
 * - v3 新增 [MANAGE_STORAGE_INSTALL_TIME]:Android 16+ 安装时授�?不应再跳设置�? * - v3 新增 [safTreeRoot]:`STORAGE_ACCESS_FRAMEWORK` 请求时携带的授权树根绝对路径
 *   (由版本策略计�?API 30�?2 为整�?Android/data,API 33+ 为包名子目录)
 */
enum class PermissionType {
    /** 传统 READ/WRITE_EXTERNAL_STORAGE 运行时权�?API 24�?9)�?*/
    EXTERNAL_STORAGE,

    /** 所有文件访问权�?MANAGE_EXTERNAL_STORAGE,可跳设置页运行时授予(API 30�?5)�?*/
    MANAGE_STORAGE,

    /**
     * Android 16 (API 36)+ 的所有文件访问权�?
     * **安装时授�?*,运行�?`ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION`
     * 已不再生效。调用方应引导用户在应用信息/商店侧开�?或改�?SHIZUKU 模式�?     */
    MANAGE_STORAGE_INSTALL_TIME,

    /**
     * SAF 授权。请求时请使�?[safTreeRoot](若非 null) 构�?     * `ACTION_OPEN_DOCUMENT_TREE` �?`EXTRA_INITIAL_URI`,
     * 以符合当�?API 级别的授权树粒度限制�?     */
    STORAGE_ACCESS_FRAMEWORK,

    /** 特权通道(Stellar/Shizuku)未运行或未授权�?*/
    SHIZUKU;

    /**
     * `STORAGE_ACCESS_FRAMEWORK` 请求对应的授权树根绝对路�?
     * 其他类型�?null�?     *
     * �?use() 在回调前填充,调用方可直接用于构�?INITIAL_URI�?     */
    var safTreeRoot: String? = null
        internal set
}
