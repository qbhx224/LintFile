package io.github.qbhx224.lintfile.io.service

import android.os.Parcel
import android.os.Parcelable

const val TYPE_FILE = 0
const val TYPE_DIR = 1
const val TYPE_OTHER = 2

/**
 * 文件服务条目:名称/类型/大小/修改时间�? * �?[IFileService.listDir] / [IFileService.stat] 一次带�?
 * 避免逐项发起 binder 调用�? */
class FileEntry : Parcelable {

    var name: String? = null
    var type: Int = TYPE_OTHER
    var size: Long = 0L
    var lastModified: Long = 0L

    constructor()

    private constructor(source: Parcel) {
        name = source.readString()
        type = source.readInt()
        size = source.readLong()
        lastModified = source.readLong()
    }

    val isDirectory: Boolean get() = type == TYPE_DIR
    val isFile: Boolean get() = type == TYPE_FILE

    override fun describeContents(): Int = 0

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeString(name)
        dest.writeInt(type)
        dest.writeLong(size)
        dest.writeLong(lastModified)
    }

    companion object {
        @JvmField
        val CREATOR: Parcelable.Creator<FileEntry> = object : Parcelable.Creator<FileEntry> {
            override fun createFromParcel(source: Parcel): FileEntry = FileEntry(source)

            override fun newArray(size: Int): Array<FileEntry?> = arrayOfNulls(size)
        }
    }
}
