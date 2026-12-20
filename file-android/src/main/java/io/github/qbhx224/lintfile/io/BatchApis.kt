// Modified from io.github.lumkit.io (LintFile, LGPL v2.1), original author: lumkit.
// Modified by qbhx224 on 2026-08-05. See README.md and NOTICE.
// Phase4: public batch APIs over IFileService with per-item fallbacks.
package io.github.qbhx224.lintfile.io

import android.os.ParcelFileDescriptor
import io.github.qbhx224.lintfile.io.service.FileServiceHolder
import java.io.IOException

/**
 * 批量探测多个路径的属�?返回 路径 -> 条目(不存�?不可访问�?null)�? *
 * 用户服务可用时一�?binder 往返完�?否则逐个回退�?[LintFile] 实例查询�? */
fun batchStat(paths: List<String>): Map<String, LintFileInfo?> {
    if (paths.isEmpty()) return emptyMap()
    val svc = try {
        FileServiceHolder.ensure()
    } catch (t: Throwable) {
        null
    }
    if (svc != null) {
        val entries = try {
            svc.stat(paths.toTypedArray())
        } catch (e: Exception) {
            null
        }
        if (entries != null) {
            return paths.mapIndexed { i, p -> p to entries.getOrNull(i)?.toLintFileInfo() }.toMap()
        }
    }
    return paths.associateWith { p ->
        val f = file(p)
        if (f.exists()) {
            LintFileInfo(f.name, f.length(), f.lastModified(), f.isDirectory(), f.isFile())
        } else {
            null
        }
    }
}

internal fun io.github.qbhx224.lintfile.io.service.FileEntry.toLintFileInfo(): LintFileInfo =
    LintFileInfo(
        name = name ?: "",
        size = size,
        lastModified = lastModified,
        isDirectory = type == io.github.qbhx224.lintfile.io.service.TYPE_DIR,
        isFile = type == io.github.qbhx224.lintfile.io.service.TYPE_FILE
    )

/**
 * 批量写入小文�?数据内联,�?fd 传递开销)�? *
 * 服务可用时一�?binder 事务携带 N 个文件内�?不可用时逐文件降级�? * 调用方按累计字节 �?900KB 分批�? */
fun batchWriteBytes(paths: List<String>, datas: List<ByteArray>): List<Boolean> {
    if (paths.isEmpty()) return emptyList()
    if (paths.size != datas.size) return paths.map { false }
    val svc = try {
        FileServiceHolder.ensure()
    } catch (t: Throwable) {
        null
    }
    if (svc != null) {
        return try {
            val lengths = datas.map { it.size }.toIntArray()
            val combined = ByteArray(datas.sumOf { it.size })
            var offset = 0
            for (d in datas) {
                System.arraycopy(d, 0, combined, offset, d.size)
                offset += d.size
            }
            svc.writeBytesBatch(paths.toTypedArray(), combined, lengths).toList()
        } catch (e: Exception) {
            paths.map { false }
        }
    }
    return paths.mapIndexed { i, p ->
        try {
            file(p).openOutputStream().use { it.write(datas[i]) }
            true
        } catch (e: Exception) {
            false
        }
    }
}

/**
 * 批量打开文件返回 fd(一�?binder �?N �?fd)�? *
 * 失败槽位�?null;服务不可用时全部 null。调用方按文件数 �?32 分批�? */
fun batchOpenFds(paths: List<String>, mode: String): List<ParcelFileDescriptor?> {
    if (paths.isEmpty()) return emptyList()
    val svc = try {
        FileServiceHolder.ensure()
    } catch (t: Throwable) {
        null
    }
    if (svc != null) {
        return try {
            svc.openFds(paths.toTypedArray(), mode).toList()
        } catch (e: Exception) {
            paths.map { null }
        }
    }
    return paths.map { null }
}

/**
 * 批量创建目录(等价多次 mkdir -p),一�?binder 往返�? *
 * 服务不可用时逐条降级�?[file].mkdirs()。调用方按文件数 �?256 分批�? */
fun batchMkdirs(paths: List<String>): List<Boolean> {
    if (paths.isEmpty()) return emptyList()
    val svc = try {
        FileServiceHolder.ensure()
    } catch (t: Throwable) {
        null
    }
    if (svc != null) {
        return try {
            svc.mkdirsBatch(paths.toTypedArray()).toList()
        } catch (e: Exception) {
            paths.map { false }
        }
    }
    return paths.map { p ->
        try {
            file(p).mkdirs()
        } catch (e: Exception) {
            false
        }
    }
}

/**
 * 批量"确保父目�?+ 创建可写文件 + 返回 fd",一�?binder 完成解压单文件前置�? *
 * 服务不可用时全部 null。调用方按文件数 �?32 分批�? */
fun batchCreateForWrite(paths: List<String>, makeParents: List<Boolean>): List<ParcelFileDescriptor?> {
    if (paths.isEmpty()) return emptyList()
    if (paths.size != makeParents.size) return paths.map { null }
    val svc = try {
        FileServiceHolder.ensure()
    } catch (t: Throwable) {
        null
    }
    if (svc != null) {
        return try {
            svc.createForWrite(paths.toTypedArray(), makeParents.toBooleanArray()).toList()
        } catch (e: Exception) {
            paths.map { null }
        }
    }
    return paths.map { null }
}
