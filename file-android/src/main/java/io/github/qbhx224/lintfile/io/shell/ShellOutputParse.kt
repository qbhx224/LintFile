// LintFile â€?shell output parsers.
package io.github.qbhx224.lintfile.io.shell

import io.github.qbhx224.lintfile.io.LintFileInfo
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale

internal fun String.parseStatSecondsToMillis(): Long =
    trim().toLongOrNull()?.let { it * 1000 } ?: 0

internal fun String.parseStatSize(): Long =
    trim().toLongOrNull() ?: 0

internal fun String.parseLsOutput(): Array<String> =
    split("\n").filter { it.isNotEmpty() && it != "." && it != ".." }.toTypedArray()

internal fun String.parseLsLaOutput(): Array<LintFileInfo> {
    val result = ArrayList<LintFileInfo>()
    for (line in lines()) {
        line.parseLsLaLine()?.let { result.add(it) }
    }
    return result.toTypedArray()
}

internal fun String.parseLsLaLine(): LintFileInfo? {
    val parts = trim().split(Regex("\\s+"))
    if (parts.size < 8) return null
    val type = parts[0].firstOrNull()
    if (type == null || (type != 'd' && type != '-' && type != 'l')) return null
    val size = parts[4].toLongOrNull() ?: return null
    var name = parts.drop(7).joinToString(" ").trim()
    if (name.isEmpty() || name == "." || name == "..") return null
    if (type == 'l') {
        name = name.substringBefore(" -> ").trim()
    }
    return LintFileInfo(
        name = name,
        size = size,
        lastModified = parseLsDate(parts[5], parts.getOrNull(6).orEmpty()),
        isDirectory = type == 'd',
        isFile = type == '-'
    )
}

private fun parseLsDate(date: String, timeOrYear: String): Long {
    if (timeOrYear.length == 4 && timeOrYear.all { it.isDigit() }) {
        return try {
            SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(date)?.time ?: 0L
        } catch (e: ParseException) {
            0L
        }
    }
    return try {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).parse("$date $timeOrYear")?.time ?: 0L
    } catch (e: ParseException) {
        0L
    }
}
