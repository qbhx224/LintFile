// IFileService.aidl
package io.github.qbhx224.lintfile.io.service;

import io.github.qbhx224.lintfile.io.service.FileEntry;

/**
 * Shizuku UserService 文件服务。
 * 服务端进程以 shell/root 身份运行(与 adb shell 同权),
 * 直接调用 libcore 文件 API,一次 binder 往返直达文件系统。
 * 路径由客户端原样传入(可能含零宽伪装字符,服务端不得剥离)。
 */
interface IFileService {
    /**
     * 批量探测路径属性。不存在的路径或不可访问的路径对应条目为 null。
     */
    FileEntry[] stat(in String[] paths);

    /**
     * 列出目录全部子项(名称/类型/大小/修改时间一次带回)。
     * 目录不存在或不可访问时返回 null。
     */
    FileEntry[] listDir(in String path);

    /**
     * 打开文件返回 fd,app 端本地流式读写,零额外 IPC。
     * mode: "r" / "w" / "rw"。失败返回 null。
     */
    ParcelFileDescriptor openFd(in String path, in String mode);

    /**
     * 便捷读(小文件,如 manifest/config)。maxLen 为读取上限,失败返回 null。
     */
    byte[] readBytes(in String path, in int maxLen);

    /**
     * 便捷写(整体覆盖)。返回是否成功。
     */
    boolean writeBytes(in String path, in byte[] data);

    /**
     * 原子创建空文件(已存在则失败),与 java.io.File.createNewFile 语义一致。
     */
    boolean createNewFile(in String path);

    boolean mkdir(in String path);

    boolean mkdirs(in String path);

    boolean delete(in String path);

    boolean deleteRecursively(in String path);

    boolean rename(in String from, in String to);

    /**
     * 批量打开文件返回 fd 数组,app 端各文件独立本地流式读写。
     * 调用方按累计字节 ≤ 900KB 或文件数 ≤ 32 分批。
     * 失败的文件对应槽位为 null(目录/不存在/权限不足),不抛整体异常。
     * 一次 binder 往返拿 N 个 fd,省掉 N 次 open 往返。
     */
    ParcelFileDescriptor[] openFds(in String[] paths, in String mode);

    /**
     * 批量便捷写(小文件,数据内联)。一次事务携带多个文件内容,无 fd 传递开销。
     * data 为所有文件内容拼接;lengths 为每文件字节长(与 paths 等长)。
     * 逐文件成功标记(失败为 false),不抛整体异常。
     * 调用方按累计字节 ≤ 900KB 或文件数 ≤ 64 分批。
     */
    boolean[] writeBytesBatch(in String[] paths, in byte[] data, in int[] lengths);

    /**
     * 批量创建目录(等价多次 mkdir -p)。一次 binder 往返。
     * paths[i] 为 null/空则对应槽位 false。逐项成功标记。
     * 调用方按文件数 ≤ 256 分批(纯路径字符串,事务开销极小)。
     */
    boolean[] mkdirsBatch(in String[] paths);

    /**
     * 批量"确保父目录 + 创建可写文件 + 返回 fd":一次事务完成解压单文件的
     * 全部前置操作(省掉 mkdirs + openFd 两次独立往返)。
     *
     * @param paths 目标文件绝对路径
     * @param makeParents 与 paths 等长;true 时先 mkdirs 父目录
     * @return 与 paths 等长的 fd 数组;失败槽位为 null
     *
     * 调用方按文件数 ≤ 32 分批(fd 传递有 binder 缓冲上限)。
     */
    ParcelFileDescriptor[] createForWrite(in String[] paths, in boolean[] makeParents);
}
