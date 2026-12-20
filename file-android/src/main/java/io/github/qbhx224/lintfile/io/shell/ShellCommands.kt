package io.github.qbhx224.lintfile.io.shell

import io.github.qbhx224.lintfile.io.path.escapeShellArg

internal fun buildDeleteCommand(path: String): String {
    val arg = path.escapeShellArg()
    return "[ -e $arg ] && (rm -f $arg || rmdir $arg) && echo 1 || echo 0"
}

internal fun buildDeleteRecursivelyCommand(path: String): String {
    val arg = path.escapeShellArg()
    return "[ -e $arg ] && rm -rf $arg && echo 1 || echo 0"
}
