package io.github.qbhx224.lintfile.io

import io.github.qbhx224.lintfile.io.path.authorityRootPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class AuthorityRootPathTest {
    @Test
    fun configurationScopeCreatesIndependentFactory() {
        val scoped = LintFileConfiguration().scope()
        assertNotNull(scoped)
    }

    @Test
    fun dataPackage_anyPackageRecognized() {
        assertEquals(
            "/storage/emulated/0/Android/data/com.other.app",
            "/storage/emulated/0/Android/data/com.other.app/cache/db".authorityRootPath()
        )
        assertEquals(
            "/storage/emulated/0/Android/data/com.foo",
            "/storage/emulated/0/Android/data/com.foo/files/a.txt".authorityRootPath()
        )
    }

    @Test
    fun dataLayerItself() {
        assertEquals("/storage/emulated/0/Android/data", "/storage/emulated/0/Android/data".authorityRootPath())
        assertEquals("/storage/emulated/0/Android/data", "/storage/emulated/0/Android/data/".authorityRootPath())
    }

    @Test
    fun obbLayer() {
        assertEquals("/storage/emulated/0/Android/obb", "/storage/emulated/0/Android/obb".authorityRootPath())
        assertEquals("/storage/emulated/0/Android/obb", "/storage/emulated/0/Android/obb/com.foo/main.obb".authorityRootPath())
    }

    @Test
    fun androidMedia_firstChild() {
        assertEquals("/storage/emulated/0/Android/media", "/storage/emulated/0/Android/media/com.foo/DCIM".authorityRootPath())
    }

    @Test
    fun androidItself() {
        assertEquals("/storage/emulated/0/Android", "/storage/emulated/0/Android".authorityRootPath())
    }

    @Test
    fun nonAndroid_fallsBackToVolumeRoot() {
        assertEquals("/storage/emulated/0", "/storage/emulated/0/Download/a.txt".authorityRootPath())
    }

    @Test
    fun androidPrefixMustBeAPathSegment() {
        assertEquals(
            "/storage/emulated/0",
            "/storage/emulated/0/Androidness/data/com.foo/file.txt".authorityRootPath()
        )
    }

    @Test
    fun sdCardVolume_dataPackage() {
        assertEquals("/storage/XXXX-XXXX/Android/data/com.foo", "/storage/XXXX-XXXX/Android/data/com.foo/files".authorityRootPath())
    }

    @Test
    fun disguisedPath_strippedBeforeAnalysis() {
        val disguised = "/storage/emulated/0/A​ndroid/data/com.foo/files"
        assertEquals("/storage/emulated/0/Android/data/com.foo", disguised.authorityRootPath())
    }
}
