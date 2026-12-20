package io.github.qbhx224.lintfile.io.access

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AccessResolver + VersionStrategy 纯逻辑单元测试。
 * 不依赖 Android framework,可在 JVM 上直接运行。
 */
class AccessResolverTest {

    private val allStrategies = listOf(
        Api24Strategy(), Api29Strategy(), Api30Strategy(),
        Api33Strategy(), Api34Strategy(), Api36Strategy()
    )

    private fun resolve(
        path: String,
        sdk: Int,
        appPrivate: Boolean = false,
        shizuku: Boolean = false,
        disguise: Boolean = false,
        safGranted: Boolean = false
    ): AccessRequirement = AccessResolver.resolve(
        purePath = path,
        sdkInt = sdk,
        isAppPrivate = appPrivate,
        ioModel = if (shizuku) IoModelParam.SHIZUKU else IoModelParam.NORMAL,
        disguiseAvailable = disguise,
        safAlreadyGranted = safGranted,
        strategies = allStrategies
    )

    // ------------------------------------------------------------------
    // 应用专属目录 / 特权模式
    // ------------------------------------------------------------------

    @Test
    fun appPrivateAlwaysNone() {
        for (sdk in intArrayOf(24, 29, 30, 33, 34, 36)) {
            assertEquals(
                "sdk=$sdk",
                AccessRequirement.None,
                resolve("/data/user/0/com.app/files/a.txt", sdk, appPrivate = true)
            )
        }
    }

    @Test
    fun shizukuModeAlwaysPrivileged() {
        for (sdk in intArrayOf(24, 30, 36)) {
            assertEquals(
                AccessRequirement.Privileged,
                resolve("/sdcard/Download/a.txt", sdk, shizuku = true)
            )
        }
    }

    // ------------------------------------------------------------------
    // 共享存储(非锁定子树)
    // ------------------------------------------------------------------

    @Test
    fun sharedStorageApi24to28_runtimeStorage() {
        for (sdk in intArrayOf(24, 26, 28)) {
            assertEquals(
                "sdk=$sdk",
                AccessRequirement.RuntimeStorage,
                resolve("/storage/emulated/0/Download/a.txt", sdk)
            )
        }
    }

    @Test
    fun sharedStorageApi29_runtimeStorage() {
        assertEquals(
            AccessRequirement.RuntimeStorage,
            resolve("/storage/emulated/0/Download/a.txt", 29)
        )
    }

    @Test
    fun sharedStorageApi30to35_manageStorage() {
        for (sdk in intArrayOf(30, 32, 33, 34, 35)) {
            assertEquals(
                "sdk=$sdk",
                AccessRequirement.ManageStorage,
                resolve("/storage/emulated/0/Download/a.txt", sdk)
            )
        }
    }

    @Test
    fun sharedStorageApi36_manageStorageInstallTime() {
        assertEquals(
            AccessRequirement.ManageStorageInstallTime,
            resolve("/storage/emulated/0/Download/a.txt", 36)
        )
        assertEquals(
            AccessRequirement.ManageStorageInstallTime,
            resolve("/storage/emulated/0/Download/a.txt", 40)
        )
    }

    // ------------------------------------------------------------------
    // 锁定子树 /Android/data/<pkg>
    // ------------------------------------------------------------------

    @Test
    fun lockedSubtreeApi24to29_runtimeStorage() {
        for (sdk in intArrayOf(24, 29)) {
            assertEquals(
                "sdk=$sdk",
                AccessRequirement.RuntimeStorage,
                resolve("/storage/emulated/0/Android/data/com.foo/files/a.txt", sdk)
            )
        }
    }

    @Test
    fun lockedSubtreeApi30_disguiseAvailable_none() {
        assertEquals(
            AccessRequirement.None,
            resolve("/storage/emulated/0/Android/data/com.foo/files", 30, disguise = true)
        )
    }

    @Test
    fun lockedSubtreeApi30_safGranted_none() {
        assertEquals(
            AccessRequirement.None,
            resolve("/storage/emulated/0/Android/data/com.foo/files", 30, safGranted = true)
        )
    }

    @Test
    fun lockedSubtreeApi30_noDisguiseNoSaf_safGrantWholeData() {
        val req = resolve("/storage/emulated/0/Android/data/com.foo/files", 30)
        assertTrue(req is AccessRequirement.SafGrant)
        // API 30–32: 授权树 = 整层 Android/data
        assertEquals(
            "/storage/emulated/0/Android/data",
            (req as AccessRequirement.SafGrant).treeRootPath
        )
    }

    @Test
    fun lockedSubtreeApi33_noDisguiseNoSaf_safGrantPackageSubdir() {
        val req = resolve("/storage/emulated/0/Android/data/com.foo/files", 33)
        assertTrue(req is AccessRequirement.SafGrant)
        // API 33: 只能到包名子目录
        assertEquals(
            "/storage/emulated/0/Android/data/com.foo",
            (req as AccessRequirement.SafGrant).treeRootPath
        )
    }

    @Test
    fun lockedSubtreeApi33_disguiseAvailable_none() {
        assertEquals(
            AccessRequirement.None,
            resolve("/storage/emulated/0/Android/data/com.foo/files", 33, disguise = true)
        )
    }

    @Test
    fun lockedSubtreeApi34_noDisguise_privilegedNotSaf() {
        // 用户偏好:零宽 → Stellar,不自动弹 SAF
        assertEquals(
            AccessRequirement.Privileged,
            resolve("/storage/emulated/0/Android/data/com.foo/files", 34)
        )
        assertEquals(
            AccessRequirement.Privileged,
            resolve("/storage/emulated/0/Android/data/com.foo/files", 35)
        )
        assertEquals(
            AccessRequirement.Privileged,
            resolve("/storage/emulated/0/Android/data", 34)
        )
    }

    @Test
    fun lockedSubtreeApi34_disguiseAvailable_none() {
        assertEquals(
            AccessRequirement.None,
            resolve("/storage/emulated/0/Android/data/com.foo/files", 34, disguise = true)
        )
    }

    @Test
    fun lockedSubtreeApi36_noDisguise_privilegedNotSaf() {
        assertEquals(
            AccessRequirement.Privileged,
            resolve("/storage/emulated/0/Android/data/com.foo/files", 36)
        )
    }

    @Test
    fun lockedSubtreeApi36_safGranted_none() {
        assertEquals(
            AccessRequirement.None,
            resolve("/storage/emulated/0/Android/data/com.foo/files", 36, safGranted = true)
        )
    }

    // ------------------------------------------------------------------
    // /Android/obb
    // ------------------------------------------------------------------

    @Test
    fun obbApi30_safGrantPointsToObbLayer() {
        val req = resolve("/storage/emulated/0/Android/obb/com.foo/main.obb", 30)
        assertTrue(req is AccessRequirement.SafGrant)
        assertEquals(
            "/storage/emulated/0/Android/obb",
            (req as AccessRequirement.SafGrant).treeRootPath
        )
    }

    @Test
    fun obbApi33_safGrantPointsToObbLayer() {
        // obb 整层在 API 33 仍允许授权
        val root = AccessResolver.safTreeRoot(
            purePath = "/storage/emulated/0/Android/obb/com.foo/main.obb",
            sdkInt = 33,
            strategies = allStrategies
        )
        assertEquals("/storage/emulated/0/Android/obb", root)
    }

    @Test
    fun obbApi34_privilegedWithoutDisguise() {
        assertEquals(
            AccessRequirement.Privileged,
            resolve("/storage/emulated/0/Android/obb/com.foo/main.obb", 34)
        )
    }

    // ------------------------------------------------------------------
    // safTreeRoot 版本差异
    // ------------------------------------------------------------------

    @Test
    fun safTreeRoot_api30_wholeDataLayer() {
        assertEquals(
            "/storage/emulated/0/Android/data",
            AccessResolver.safTreeRoot(
                "/storage/emulated/0/Android/data/com.foo/files", 30, allStrategies
            )
        )
    }

    @Test
    fun safTreeRoot_api33_packageSubdir() {
        assertEquals(
            "/storage/emulated/0/Android/data/com.foo",
            AccessResolver.safTreeRoot(
                "/storage/emulated/0/Android/data/com.foo/files", 33, allStrategies
            )
        )
    }

    @Test
    fun safTreeRoot_api33_otherPackageAlsoWorks() {
        // 访问第三方包名时授权根应对准目标包,而非本应用包名
        assertEquals(
            "/storage/emulated/0/Android/data/com.other.app",
            AccessResolver.safTreeRoot(
                "/storage/emulated/0/Android/data/com.other.app/cache", 33, allStrategies
            )
        )
    }

    @Test
    fun safTreeRoot_api36_packageSubdir() {
        assertEquals(
            "/storage/emulated/0/Android/data/com.foo",
            AccessResolver.safTreeRoot(
                "/storage/emulated/0/Android/data/com.foo", 36, allStrategies
            )
        )
    }

    @Test
    fun safTreeRoot_sdCardVolume() {
        assertEquals(
            "/storage/XXXX-XXXX/Android/data",
            AccessResolver.safTreeRoot(
                "/storage/XXXX-XXXX/Android/data/com.foo/files", 30, allStrategies
            )
        )
        assertEquals(
            "/storage/XXXX-XXXX/Android/data/com.foo",
            AccessResolver.safTreeRoot(
                "/storage/XXXX-XXXX/Android/data/com.foo/files", 33, allStrategies
            )
        )
    }

    // ------------------------------------------------------------------
    // 未来版本兜底
    // ------------------------------------------------------------------

    @Test
    fun unknownFutureSdkFallsBackToLatestStrategy() {
        // sdk 99 → Api36Strategy
        assertEquals(
            AccessRequirement.ManageStorageInstallTime,
            resolve("/sdcard/a.txt", 99)
        )
        // 包名子目录:最新策略零宽失败 → 特权(不自动 SAF)
        assertEquals(
            AccessRequirement.Privileged,
            resolve("/sdcard/Android/data/com.foo/x", 99)
        )
        // data 整层:特权
        assertEquals(
            AccessRequirement.Privileged,
            resolve("/sdcard/Android/data", 99)
        )
    }

    // ------------------------------------------------------------------
    // PathCategory 工具
    // ------------------------------------------------------------------

    @Test
    fun lockedSubtreeRoot_dataPackage() {
        assertEquals(
            "/sdcard/Android/data/com.example",
            PathCategory.lockedSubtreeRoot("/sdcard/Android/data/com.example/files/a.txt")
        )
        assertEquals(
            "/sdcard/Android/data/com.example",
            PathCategory.lockedSubtreeRoot("/sdcard/Android/data/com.example")
        )
        assertEquals(
            "/sdcard/Android/data",
            PathCategory.lockedSubtreeRoot("/sdcard/Android/data")
        )
        assertEquals(
            "/sdcard/Android/obb",
            PathCategory.lockedSubtreeRoot("/sdcard/Android/obb/com.x/y.obb")
        )
        assertEquals(
            null,
            PathCategory.lockedSubtreeRoot("/sdcard/Android/media/a.mp3")
        )
        assertEquals(
            null,
            PathCategory.lockedSubtreeRoot("/sdcard/Download/a.txt")
        )
    }

    @Test
    fun packageInLockedSubtree_extractsPackageName() {
        assertEquals(
            "com.foo.bar",
            PathCategory.packageInLockedSubtree("/sdcard/Android/data/com.foo.bar/files")
        )
        assertEquals(
            null,
            PathCategory.packageInLockedSubtree("/sdcard/Android/obb/com.foo")
        )
        assertEquals(
            null,
            PathCategory.packageInLockedSubtree("/sdcard/Android/data")
        )
    }
}
