package com.codetrio.spatialflow.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionUtilsTest {

    @Test
    fun `hotfix and multi-part versions compare monotonically`() {
        assertTrue(VersionUtils.isNewer("v1.8.3.1", "1.8.3"))
        assertTrue(VersionUtils.isNewer("1.8.3.2", "1.8.3.1"))
        assertTrue(VersionUtils.isNewer("v1.8.4", "1.8.3.1"))
        assertTrue(VersionUtils.isNewer("v2.0", "1.8.3.1"))
        assertFalse(VersionUtils.isNewer("v1.8.3.1", "1.8.3.1"))
        assertFalse(VersionUtils.isNewer("v1.8.3", "1.8.3.1"))
    }

    @Test
    fun `prerelease upgrades to stable and newer prerelease`() {
        assertTrue(VersionUtils.isNewer("v1.8.4", "1.8.4-beta1"))
        assertTrue(VersionUtils.isNewer("v1.8.4-beta2", "1.8.4-beta1"))
        assertTrue(VersionUtils.isNewer("v1.8.4-rc1", "1.8.4-beta2"))
        assertFalse(VersionUtils.isNewer("v1.8.4-beta1", "1.8.4"))
        assertFalse(VersionUtils.isNewer("v1.8.4-beta1", "1.8.4-beta1"))
    }

    @Test
    fun `strips tags metadata and parenthetical labels cleanly`() {
        assertTrue(VersionUtils.isNewer("v1.8.3.1 (Hotfix)", "1.8.3"))
        assertTrue(VersionUtils.isNewer("v1.8.4+20261217", "1.8.3.1"))
        assertFalse(VersionUtils.isNewer("v1.8.3.1+12", "1.8.3.1"))
    }
}
