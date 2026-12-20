package io.github.qbhx224.lintfile.model

import android.os.Environment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.qbhx224.lintfile.io.LintFile
import io.github.qbhx224.lintfile.io.file
import io.github.qbhx224.lintfile.io.impl.DefaultFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel : ViewModel() {

    val hasManageExternalStorage = MutableStateFlow(false)

    private val _currentFile: MutableStateFlow<LintFile> =
        MutableStateFlow(DefaultFile(Environment.getExternalStorageDirectory().absolutePath))
    val currentFile = _currentFile.asStateFlow()

    private val _entries = MutableStateFlow<List<LintFile>>(emptyList())
    val entries = _entries.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    /**
     * 目录列表缓存(LRU):后退/再进入已浏览过的目录不重拉。
     * 文件管理器常见行为:返回上级保持原列表,不闪 loading、不重扫。
     */
    private val listingCache = object : LinkedHashMap<String, List<LintFile>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LintFile>>): Boolean =
            size > 32
    }

    fun pop(onTop: () -> Unit = {}) {
        val path = _currentFile.value.getParent()
        if (path.isEmpty()) {
            onTop()
            return
        }
        _currentFile.value = file(path)
        // 后退:优先缓存,无缓存才加载
        loadCurrent(force = false)
    }

    fun push(target: LintFile) {
        _currentFile.value = file(target.path)
        loadCurrent(force = false)
    }

    /** 从列表点开子项时调用(与 push 相同,但强制刷新可选)。 */
    fun refresh() {
        loadCurrent(force = true)
    }

    /**
     * 加载当前目录列表。
     *
     * @param force true 时忽略缓存重新扫描(下拉刷新/删除后)
     * @param onLoaded 加载完成后回调(用于路径栏等副作用)
     */
    fun loadCurrent(force: Boolean = false, onLoaded: (() -> Unit)? = null) {
        val dir = _currentFile.value
        val key = dir.path.stripHiddenForCache()
        val cached = if (!force) listingCache[key] else null
        if (cached != null) {
            _entries.value = cached
            onLoaded?.invoke()
            return
        }
        _isLoading.value = true
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) {
                dir.listFiles().sortedWith(ENTRY_ORDER)
            }
            listingCache[key] = list
            _entries.value = list
            _isLoading.value = false
            onLoaded?.invoke()
        }
    }

    /** 删除/改名后使缓存失效(保证下次进入看到新状态)。 */
    fun invalidateCache(dirPath: String? = null) {
        if (dirPath == null) listingCache.clear()
        else listingCache.remove(dirPath.stripHiddenForCache())
    }

    private companion object {
        val ENTRY_ORDER: Comparator<LintFile> = compareBy(
            { !it.name.startsWith(".") },
            { !it.name.startsWith("-") },
            { !it.isDirectory() },
            { f ->
                val c = f.name.firstOrNull()
                when {
                    c?.isUpperCase() == true -> 0
                    c?.isLowerCase() == true -> 1
                    else -> 2
                }
            },
            { it.name },
        )
    }
}

private fun String.stripHiddenForCache(): String =
    replace("‍", "").replace("​", "").replace("‌", "")
