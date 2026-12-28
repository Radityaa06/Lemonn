// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android

import org.lemonn.android.update.RawReleaseAsset
import org.lemonn.android.update.UpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManagerTest {
    @Test
    fun versionComparisonHandlesLeadingVAndPatchParts() {
        assertTrue(UpdateManager.isNewerVersion("v1.0.3", "1.0"))
        assertTrue(UpdateManager.isNewerVersion("v1.1", "1.0.9"))
        assertTrue(UpdateManager.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(UpdateManager.isNewerVersion("v1.0.0", "1.0"))
        assertFalse(UpdateManager.isNewerVersion("v0.9.9", "1.0"))
        assertFalse(UpdateManager.isNewerVersion("", "1.0"))
    }

    @Test
    fun allowedHttpsUrlAcceptsOnlyGitHubHttps() {
        assertTrue(UpdateManager.isAllowedHttpsUrl("https://api.github.com/repos/Radityaa06/Lemonn/releases/latest"))
        assertTrue(UpdateManager.isAllowedHttpsUrl("https://github.com/Radityaa06/Lemonn/releases/download/v1.0.4/Lemonn.apk"))
        assertTrue(UpdateManager.isAllowedHttpsUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))

        assertFalse(UpdateManager.isAllowedHttpsUrl("http://github.com/Radityaa06/Lemonn/releases/download/v1.0.4/Lemonn.apk"))
        assertFalse(UpdateManager.isAllowedHttpsUrl("https://evil.example/Lemonn.apk"))
        assertFalse(UpdateManager.isAllowedHttpsUrl("https://github.com.evil.example/Lemonn.apk"))
    }

    @Test
    fun selectApkAssetPicksApkAndParsesSha256Digest() {
        val hash = "a".repeat(64)
        val assets = listOf(
            RawReleaseAsset("Lemonn-macOS-universal.zip", "https://github.com/x/mac.zip", 100L, null),
            RawReleaseAsset("Lemonn-android-release.apk", "https://github.com/x/Lemonn-android-release.apk", 12345L, "sha256:$hash"),
        )
        val picked = UpdateManager.selectApkAssetFromList(assets)
        assertNotNull(picked)
        assertEquals("Lemonn-android-release.apk", picked?.name)
        assertEquals(hash, picked?.sha256Hex)

        val macOnly = listOf(
            RawReleaseAsset("Lemonn-macOS-universal.zip", "https://github.com/x/mac.zip", 100L, null),
        )
        assertNull(UpdateManager.selectApkAssetFromList(macOnly))
    }
}
