// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.lemonn.android.engine.ArchiveEngine
import org.lemonn.android.engine.HashEngine
import org.lemonn.android.model.CircleMode
import org.lemonn.android.model.FileCategory
import org.lemonn.android.model.SliceAction
import org.lemonn.android.model.SliceCatalog
import org.lemonn.android.model.formatFileSize
import org.lemonn.android.saf.OutputWriter
import org.lemonn.android.saf.SafHelper

class Stage2UnitTest {
    @Test
    fun fileSizeFormatting() {
        assertEquals("0 B", formatFileSize(0))
        assertEquals("512 B", formatFileSize(512))
        assertEquals("1.5 KB", formatFileSize(1536))
        assertEquals("3.2 MB", formatFileSize((3.2 * 1024 * 1024).toLong()))
    }

    @Test
    fun categoryDetectionMatchesExtensionsAndMimes() {
        assertEquals(FileCategory.IMAGE, SafHelper.detectCategory("photo.heic", "image/heic"))
        assertEquals(FileCategory.PDF, SafHelper.detectCategory("doc.pdf", "application/pdf"))
        assertEquals(FileCategory.VIDEO, SafHelper.detectCategory("clip.mp4", "video/mp4"))
        assertEquals(FileCategory.AUDIO, SafHelper.detectCategory("song.mp3", "audio/mpeg"))
        assertEquals(FileCategory.ARCHIVE, SafHelper.detectCategory("backup.zip", "application/zip"))
    }

    @Test
    fun mobileCatalogFillsAllSixConvertToolsAndActionsSlots() {
        // Default Convert (6/6)
        assertEquals(6, SliceCatalog.slicesFor(CircleMode.CONVERT, null).count { it.enabled })
        // Image Convert (6/6)
        assertEquals(6, SliceCatalog.slicesForCategory(CircleMode.CONVERT, FileCategory.IMAGE).count { it.enabled })
        // Video Convert (6/6)
        assertEquals(6, SliceCatalog.slicesForCategory(CircleMode.CONVERT, FileCategory.VIDEO).count { it.enabled })
        // Image Tools (6/6)
        assertEquals(6, SliceCatalog.slicesForCategory(CircleMode.TOOLS, FileCategory.IMAGE).count { it.enabled })
        // Actions (6/6)
        assertEquals(6, SliceCatalog.slicesFor(CircleMode.ACTIONS, null).count { it.enabled })

        // PDF, Audio, Docs, Archive & Video Tools now fill all 6/6 real working slices
        assertEquals(
            setOf(
                SliceAction.PDF_TO_PNG,
                SliceAction.PDF_TO_JPG,
                SliceAction.PDF_TO_GRAY_PDF,
                SliceAction.PDF_COMPRESS,
                SliceAction.PDF_ROTATE_90,
                SliceAction.TO_ZIP,
            ),
            SliceCatalog.slicesForCategory(CircleMode.CONVERT, FileCategory.PDF).filter { it.enabled }.mapNotNull { it.action }.toSet(),
        )
        assertEquals(
            setOf(
                SliceAction.TO_M4A,
                SliceAction.TO_WAV,
                SliceAction.AUDIO_TRIM_30S,
                SliceAction.TO_ZIP,
                SliceAction.FILE_INFO,
                SliceAction.SHA256,
            ),
            SliceCatalog.slicesForCategory(CircleMode.CONVERT, FileCategory.AUDIO).filter { it.enabled }.mapNotNull { it.action }.toSet(),
        )
        assertEquals(
            setOf(
                SliceAction.DOC_TO_PDF,
                SliceAction.DOC_TO_TXT,
                SliceAction.DOC_TO_HTML,
                SliceAction.DOC_COPY_TEXT,
                SliceAction.DOC_STATS,
                SliceAction.TO_ZIP,
            ),
            SliceCatalog.slicesForCategory(CircleMode.CONVERT, FileCategory.DOCUMENT).filter { it.enabled }.mapNotNull { it.action }.toSet(),
        )
        assertEquals(
            setOf(
                SliceAction.ZIP_EXTRACT,
                SliceAction.ZIP_LIST,
                SliceAction.TO_ZIP,
                SliceAction.FILE_INFO,
                SliceAction.SHA256,
                SliceAction.DIRECT_SHARE,
            ),
            SliceCatalog.slicesForCategory(CircleMode.CONVERT, FileCategory.ARCHIVE).filter { it.enabled }.mapNotNull { it.action }.toSet(),
        )
        assertEquals(
            setOf(
                SliceAction.VIDEO_MUTE,
                SliceAction.VIDEO_SNAPSHOT,
                SliceAction.TO_MP4_720P,
                SliceAction.TO_MP4_480P,
                SliceAction.VIDEO_TRIM_15S,
                SliceAction.TO_M4A,
            ),
            SliceCatalog.slicesForCategory(CircleMode.TOOLS, FileCategory.VIDEO).filter { it.enabled }.mapNotNull { it.action }.toSet(),
        )
    }

    @Test
    fun zipEntrySanitizationBlocksTraversal() {
        assertEquals("secret.txt", ArchiveEngine.sanitizeEntryName("../../etc/secret.txt"))
        assertEquals("photo.png", ArchiveEngine.sanitizeEntryName("C:\\temp\\photo.png"))
        val used = mutableSetOf<String>()
        assertEquals("a.png", ArchiveEngine.makeUniqueName("a.png", used))
        assertEquals("a_2.png", ArchiveEngine.makeUniqueName("a.png", used))
        assertTrue(used.size == 2)
    }

    @Test
    fun sha256MatchesKnownVector() {
        val digest = HashEngine.sha256Hex("hello".byteInputStream())
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824", digest)
    }

    @Test
    fun renameStemSanitizationRemovesIllegalChars() {
        assertEquals("my_photo_2026", OutputWriter.sanitizeStem("  my/photo:2026..  "))
        assertEquals("", OutputWriter.sanitizeStem("   ...  "))
    }
}
