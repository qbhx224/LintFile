package io.github.qbhx224.lintfile.io.impl

/** v3 兼容别名：实现已迁至 backend 与 shell，旧 import 仍可用但已弃用。 */
@Deprecated(
    message = "Moved to io.github.qbhx224.lintfile.io.backend.DefaultFile",
    replaceWith = ReplaceWith(
        "DefaultFile",
        "io.github.qbhx224.lintfile.io.backend.DefaultFile",
    ),
)
typealias DefaultFile = io.github.qbhx224.lintfile.io.backend.DefaultFile

@Deprecated(
    message = "Moved to io.github.qbhx224.lintfile.io.backend.ShizukuFile",
    replaceWith = ReplaceWith(
        "ShizukuFile",
        "io.github.qbhx224.lintfile.io.backend.ShizukuFile",
    ),
)
typealias ShizukuFile = io.github.qbhx224.lintfile.io.backend.ShizukuFile

@Deprecated(
    message = "Moved to io.github.qbhx224.lintfile.io.backend.StorageAccessFrameworkFile",
    replaceWith = ReplaceWith(
        "StorageAccessFrameworkFile",
        "io.github.qbhx224.lintfile.io.backend.StorageAccessFrameworkFile",
    ),
)
typealias StorageAccessFrameworkFile = io.github.qbhx224.lintfile.io.backend.StorageAccessFrameworkFile

@Deprecated(
    message = "Moved to io.github.qbhx224.lintfile.io.shell.buildDeleteCommand",
    replaceWith = ReplaceWith(
        "buildDeleteCommand(path)",
        "io.github.qbhx224.lintfile.io.shell.buildDeleteCommand",
    ),
)
fun buildDeleteCommand(path: String): String =
    io.github.qbhx224.lintfile.io.shell.buildDeleteCommand(path)

@Deprecated(
    message = "Moved to io.github.qbhx224.lintfile.io.shell.buildDeleteRecursivelyCommand",
    replaceWith = ReplaceWith(
        "buildDeleteRecursivelyCommand(path)",
        "io.github.qbhx224.lintfile.io.shell.buildDeleteRecursivelyCommand",
    ),
)
fun buildDeleteRecursivelyCommand(path: String): String =
    io.github.qbhx224.lintfile.io.shell.buildDeleteRecursivelyCommand(path)
