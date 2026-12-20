# LintFile 架构说明

```
┌─────────────────────────────────────────────────────────────┐
│  io/  公开门面 (package io.github.qbhx224.lintfile.io)        │
│    LintFile · LintFileConfiguration · file() · use()         │
│    openInput/Output · batch* · pathHandle · isSafDir         │
└────────────┬───────────────────────────────┬────────────────┘
             │                               │
   ┌─────────▼─────────┐          ┌──────────▼──────────┐
   │ access/  授权策略  │          │ batch/  批量写入    │
   │ AccessResolver    │          │ DirDeduper          │
   │ VersionStrategy   │          │ WriteBatcher        │
   │ AccessRequirement │          │ ExtractSession      │
   └─────────┬─────────┘          └──────────┬──────────┘
             │                               │
   ┌─────────▼───────────────────────────────▼──────────┐
   │ backend/  后端路由与实现                             │
   │   BackendRouter.create(path)  策略:零宽→SAF→Stellar  │
   │   DefaultFile · StorageAccessFrameworkFile          │
   │   ShizukuFile                                       │
   └─────────┬───────────────────────────────┬──────────┘
             │                               │
   ┌─────────▼─────────┐          ┌──────────▼──────────┐
   │ saf/ (saf.kt)     │          │ privileged 通道      │
   │ URI · 覆盖判定    │          │ service/ AIDL+Holder │
   │ 授权选择器 Intent │          │ shell/  命令+进程     │
   └───────────────────┘          └─────────────────────┘

   path 纯函数(卷根/子树根/零宽/规范化) 位于 io 包 PathOps.kt / PathRoots.kt
   (JVM 可测;与 access.PathCategory 语义对齐)
   data/  PermissionType · IoModel
   impl/  Compat.kt  旧包名 typealias(默认 DefaultFile 等)
```

## 职责边界

| 层 | 做什么 | 不做什么 |
|----|--------|----------|
| **io 门面** | 对外 API、组合各层 | 不做版本策略、不写文件系统 |
| **access** | 纯计算「需要什么授权」 | 不碰 Context/权限 API |
| **backend** | 按路径+授权选后端并实现文件操作 | 不弹权限 UI |
| **batch** | 目录去重、批量写、解压会话 | 不选后端 |
| **saf** | DocumentsProvider URI、持久化授权 | 不决定「要不要 SAF」(在 backend/access) |
| **service/shell** | Stellar 用户服务、shell 进程 | 不做路径策略 |

## 后端选择 (NORMAL 模式,API 30+ 锁定子树)

1. 零宽伪装可 `list` → `DefaultFile`
2. SAF **路径级**覆盖 → `StorageAccessFrameworkFile`
3. Stellar 可用 → `ShizukuFile`
4. 否则 → `StorageAccessFrameworkFile`(`use()` 引导授权)

SHIZUKU 模式:一律 `ShizukuFile`。

## 扩展点

- 新 Android 版本 → `access/VersionStrategies.kt` 加一个 `VersionStrategy`
- 新后端 → `backend/BackendRouter` 加分支
- 批量策略 → `batch/WriteBatcher`
