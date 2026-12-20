package io.github.qbhx224.lintfile.bench

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 性能基准页。
 *
 * 在同一 APK 内对比四条写入路径耗时,用于:
 * - 模拟器回归(无需旧版 APK)
 * - Stellar vs NORMAL 模式对照
 * - 验证 DirDeduper / ExtractSession / batchOpenFds 的实际收益
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BenchScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var dirCount by remember { mutableStateOf("200") }
    var fileCount by remember { mutableStateOf("2000") }
    var smallSize by remember { mutableStateOf("4096") }
    var running by remember { mutableStateOf(false) }
    var runningLabel by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf<Float?>(null) }
    var results by remember { mutableStateOf<List<BenchResult>>(emptyList()) }
    var env by remember { mutableStateOf(BenchEnv()) }
    var baseRoot by remember { mutableStateOf("") }
    var includeConcurrent by remember { mutableStateOf(true) }
    var preset by remember { mutableStateOf(BenchPreset.MEDIUM) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        baseRoot = BenchmarkRunner.resolveRoot(context)
        env = BenchEnv()
    }

    fun applyPreset(p: BenchPreset) {
        preset = p
        dirCount = p.dirs.toString()
        fileCount = p.files.toString()
        smallSize = p.smallBytes.toString()
    }

    fun parseConfig(): BenchConfig? {
        val d = dirCount.toIntOrNull()?.takeIf { it in 1..5000 } ?: return null
        val f = fileCount.toIntOrNull()?.takeIf { it in 1..50_000 } ?: return null
        val s = smallSize.toIntOrNull()?.takeIf { it in 1..(512 * 1024) } ?: return null
        return BenchConfig(dirCount = d, fileCount = f, smallFileSize = s)
    }

    fun runAll() {
        val config = parseConfig()
        if (config == null) {
            scope.launch { snackbar.showSnackbar("参数无效:dirs 1-5000, files 1-50000, size 1-524288") }
            return
        }
        running = true
        results = emptyList()
        progress = 0f
        env = BenchEnv()
        scope.launch {
            try {
                val all = withContext(Dispatchers.IO) {
                    BenchmarkRunner.runSuite(
                        baseRoot = baseRoot,
                        config = config,
                        includeConcurrent = includeConcurrent,
                    ) { r ->
                        // progress 更新需回主线程时由 collect 处理;这里简单同步写
                    }
                }
                results = all
                // 逐条已全部完成后一次性赋值即可;再补一条 snackbar
                val naive = all.firstOrNull { it.id == "naive" && it.success }
                val extract = all.firstOrNull { it.id == "extract" && it.success }
                val msg = if (naive != null && extract != null && naive.elapsedMs > 0) {
                    val speedup = naive.elapsedMs.toDouble() / extract.elapsedMs.coerceAtLeast(1)
                    String.format("完成 · ExtractSession 较 naive 快 %.1fx", speedup)
                } else {
                    "基准完成"
                }
                snackbar.showSnackbar(msg)
            } catch (t: Throwable) {
                snackbar.showSnackbar("基准失败: ${t.message}")
            } finally {
                running = false
                progress = null
                runningLabel = ""
            }
        }
    }

    fun runOne(id: String) {
        val config = parseConfig() ?: run {
            scope.launch { snackbar.showSnackbar("参数无效") }
            return
        }
        running = true
        runningLabel = id
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) {
                    when (id) {
                        "naive" -> BenchmarkRunner.runNaive(baseRoot, config)
                        "extract" -> BenchmarkRunner.runExtractSession(baseRoot, config)
                        "batchFd" -> BenchmarkRunner.runBatchOpenFds(baseRoot, config)
                        "dedup" -> BenchmarkRunner.runDirDedup(baseRoot, config)
                        "concurrent" -> BenchmarkRunner.runConcurrentOpen(baseRoot, config)
                        else -> error("unknown $id")
                    }
                }
                // 替换同 id 旧结果
                results = results.filterNot { it.id == r.id } + r
                snackbar.showSnackbar("${r.name}: ${r.summary()}")
            } catch (t: Throwable) {
                snackbar.showSnackbar("失败: ${t.message}")
            } finally {
                running = false
                runningLabel = ""
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("性能基准") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { if (!running) runAll() }, enabled = !running) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "全套件")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ---- 环境 ----
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("环境", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(env.describe(), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        Text(
                            "root: $baseRoot",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                        )
                    }
                }
            }

            // ---- 预设 ----
            item {
                Text("预设负载", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BenchPreset.entries.forEach { p ->
                        FilterChip(
                            selected = preset == p,
                            onClick = { if (!running) applyPreset(p) },
                            label = { Text(p.label) },
                            enabled = !running,
                        )
                    }
                }
            }

            // ---- 参数 ----
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dirCount,
                        onValueChange = { dirCount = it },
                        label = { Text("目录数") },
                        modifier = Modifier.weight(1f),
                        enabled = !running,
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = fileCount,
                        onValueChange = { fileCount = it },
                        label = { Text("文件数") },
                        modifier = Modifier.weight(1f),
                        enabled = !running,
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = smallSize,
                        onValueChange = { smallSize = it },
                        label = { Text("小文件 B") },
                        modifier = Modifier.weight(1f),
                        enabled = !running,
                        singleLine = true,
                    )
                }
            }

            item {
                val cfg = parseConfig()
                val bytes = cfg?.totalBytes ?: 0L
                Text(
                    "负载 ≈ ${cfg?.dirCount ?: 0} 目录 · ${cfg?.fileCount ?: 0} 小文件 + ${cfg?.largeFileCount ?: 0} 大文件 · " +
                            "≈ ${bytes / (1024.0 * 1024.0)} MB",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = includeConcurrent,
                        onClick = { includeConcurrent = !includeConcurrent },
                        label = { Text("含并发子项") },
                        enabled = !running,
                    )
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = { if (!running) runAll() },
                        enabled = !running,
                    ) {
                        if (running && runningLabel.isEmpty()) {
                            CircularProgressIndicator(Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Speed, contentDescription = null)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(if (running) "运行中…" else "跑全套件")
                    }
                }
            }

            if (running && runningLabel.isNotEmpty()) {
                item {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text("单项: $runningLabel", style = MaterialTheme.typography.bodySmall)
                }
            }

            // ---- 单项按钮 ----
            item {
                Text("单项运行", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { runOne("naive") }, enabled = !running, modifier = Modifier.weight(1f)) {
                        Text("naive", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = { runOne("extract") }, enabled = !running, modifier = Modifier.weight(1f)) {
                        Text("extract", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = { runOne("batchFd") }, enabled = !running, modifier = Modifier.weight(1f)) {
                        Text("batchFd", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = { runOne("dedup") }, enabled = !running, modifier = Modifier.weight(1f)) {
                        Text("dedup", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = { runOne("concurrent") }, enabled = !running, modifier = Modifier.weight(1f)) {
                        Text("concurrent", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            // ---- 结果 ----
            item {
                Text("结果", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            if (results.isEmpty()) {
                item {
                    Text(
                        "尚未运行。建议先跑全套件,对比 naive vs extract 的耗时比。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(results, key = { it.id }) { r ->
                ResultCard(r, baseline = results.firstOrNull { it.id == "naive" })
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

private enum class BenchPreset(
    val label: String,
    val dirs: Int,
    val files: Int,
    val smallBytes: Int,
) {
    LIGHT("轻 50/500", 50, 500, 2048),
    MEDIUM("中 200/2000", 200, 2000, 4096),
    HEAVY("重 500/5000", 500, 5000, 4096),
    STRESS("压 1000/20000", 1000, 20000, 4096),
}

@Composable
private fun ResultCard(r: BenchResult, baseline: BenchResult?) {
    val color = when {
        !r.success -> MaterialTheme.colorScheme.errorContainer
        r.id == "naive" -> MaterialTheme.colorScheme.surfaceVariant
        baseline != null && baseline.success && baseline.elapsedMs > 0 && r.id != "naive" -> {
            // 相对 naive 的加速比卡片用 primary 容器
            MaterialTheme.colorScheme.primaryContainer
        }
        else -> MaterialTheme.colorScheme.surface
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = color),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(r.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (r.elapsedMs >= 1000) String.format("%.2fs", r.elapsedMs / 1000.0) else "${r.elapsedMs}ms",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Text(r.summary(), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            if (baseline != null && baseline.success && r.success && r.id != "naive" && baseline.elapsedMs > 0) {
                val x = baseline.elapsedMs.toDouble() / r.elapsedMs.coerceAtLeast(1)
                Text(
                    String.format("vs naive: %.1fx %s", x, if (x >= 1) "faster" else "slower"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (x >= 1) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            if (!r.success && r.error != null) {
                Text(r.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
