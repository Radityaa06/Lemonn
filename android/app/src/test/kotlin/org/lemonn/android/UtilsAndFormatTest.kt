// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android

import org.lemonn.android.engine.ArchiveEngine
import org.lemonn.android.engine.DocumentEngine
import org.lemonn.android.engine.MediaEngine
import org.lemonn.android.model.CircleMode
import org.lemonn.android.model.FileCategory
import org.lemonn.android.model.SliceCatalog
import org.lemonn.android.model.SliceSubfolder
import org.lemonn.android.model.formatFileSize
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.lemonn.android.saf.OutputWriter
import org.lemonn.android.ui.components.AppTourCatalog
import org.lemonn.android.ui.screens.GuideCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UtilsAndFormatTest {
    @Test
    fun sanitizeStemStripsIllegalCharactersAndSpaces() {
        assertEquals("my_photo_1", OutputWriter.sanitizeStem("  my/photo:1  "))
        assertEquals("report_2026", OutputWriter.sanitizeStem("report*2026..."))
        assertEquals("", OutputWriter.sanitizeStem("   ...  "))
    }

    @Test
    fun formatFileSizeCoversBytesKbMbGb() {
        assertEquals("0 B", formatFileSize(0L))
        assertEquals("512 B", formatFileSize(512L))
        assertEquals("1.0 KB", formatFileSize(1024L))
        assertEquals("2.5 MB", formatFileSize((2.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun sliceCatalogAlwaysReturnsSixValidSlices() {
        val cats: List<FileCategory?> = listOf(null) + FileCategory.entries
        for (mode in CircleMode.entries) {
            for (cat in cats) {
                val slices = SliceCatalog.slicesForCategory(mode, cat)
                assertEquals("Expected 6 slices for $mode/$cat", 6, slices.size)
                slices.filter { it.enabled }.forEach { slice ->
                    assertTrue(
                        "Enabled slice ${slice.id} missing action or subfolder",
                        slice.action != null || slice.subfolder != null,
                    )
                }
            }
        }
        // Verify every Convert and Tools subfolder exposes 6 enabled direct-action slices
        for (mode in listOf(CircleMode.CONVERT, CircleMode.TOOLS)) {
            for (sub in SliceSubfolder.entries) {
                val slices = SliceCatalog.slicesForCategory(mode, null, sub)
                assertEquals("Expected 6 slices for $mode/$sub", 6, slices.size)
                assertTrue(
                    "Expected all 6 slices enabled for $mode/$sub",
                    slices.all { it.enabled && it.action != null },
                )
            }
        }
    }

    @Test
    fun documentEngineConvertsAndComputesStats() {
        val cleaned = DocumentEngine.toPlainTextString(
            "<h1>Hello</h1><p>World &amp; <b>Lemonn</b></p>",
            "notes.html",
        )
        assertTrue(cleaned.contains("Hello"))
        assertTrue(cleaned.contains("World & Lemonn"))
        assertFalse(cleaned.contains("<h1>"))

        val html = DocumentEngine.toStyledHtmlString("# Title\n- **Item** one\nPlain line", "doc.md")
        assertTrue(html.contains("<h1>Title</h1>"))
        assertTrue(html.contains("<li><strong>Item</strong> one</li>"))
        assertTrue(html.contains("<p>Plain line</p>"))

        val stats = DocumentEngine.computeStats("one two three\nfour five")
        assertTrue(stats.contains("Words: 5"))
        assertTrue(stats.contains("Lines: 2"))

        val md = DocumentEngine.toMarkdownString("<h1>Head</h1><p><strong>Bold</strong></p>", "page.html")
        assertTrue(md.contains("# Head"))
        assertTrue(md.contains("**Bold**"))

        val csv = DocumentEngine.toCsvString("Name: Alice\nRole: Dev, Lead")
        assertTrue(csv.contains("Name,Alice"))
        assertTrue(csv.contains("Role,\"Dev, Lead\""))

        assertEquals("a\n\nb", DocumentEngine.cleanWhitespace("a  \n\n\n\nb  "))
        assertEquals("Alpha\nbeta\nGamma", DocumentEngine.sortLines("Gamma\n\nAlpha\nbeta"))
        assertEquals("one\ntwo", DocumentEngine.dedupLines("one\ntwo\none"))
        assertEquals("HELLO", DocumentEngine.toUpperCaseText("hello"))
    }

    @Test
    fun archiveBuildsValidPosixTarHeaderAndMediaBuildsAiffHeader() {
        val tar = ArchiveEngine.buildTarHeader("hello.txt", 128L)
        assertEquals(512, tar.size)
        assertEquals("ustar", String(tar, 257, 5, Charsets.US_ASCII))
        assertEquals("hello.txt", String(tar, 0, 9, Charsets.UTF_8))

        val aiff = MediaEngine.buildAiffHeader(pcmDataSize = 2000L, sampleRate = 44100, channels = 2, numSampleFrames = 500)
        assertEquals(54, aiff.size)
        assertEquals("FORM", String(aiff, 0, 4, Charsets.US_ASCII))
        assertEquals("AIFF", String(aiff, 8, 4, Charsets.US_ASCII))
        assertEquals("COMM", String(aiff, 12, 4, Charsets.US_ASCII))
        assertEquals("SSND", String(aiff, 38, 4, Charsets.US_ASCII))
    }

    @Test
    fun presetDefaultsContainValidSliceActions() {
        val presets = org.lemonn.android.model.PresetDefaults.initial
        assertTrue(presets.isNotEmpty())
        presets.forEach { preset ->
            assertFalse("Preset label blank", preset.label.isBlank())
            val action = org.lemonn.android.model.SliceAction.valueOf(preset.actionName)
            assertTrue(action.name == preset.actionName)
        }
    }

    @Test
    fun archiveEngineBlocksUnsafeZipPaths() {
        assertTrue(ArchiveEngine.isSafeZipEntryName("docs/report.pdf"))
        assertFalse(ArchiveEngine.isSafeZipEntryName("../evil.sh"))
        assertFalse(ArchiveEngine.isSafeZipEntryName("/etc/passwd"))
        assertFalse(ArchiveEngine.isSafeZipEntryName("a/../../b.txt"))
    }

    @Test
    fun mediaEngineBuildsValidWavHeader() {
        val header = MediaEngine.buildWavHeader(
            pcmDataSize = 1000L,
            sampleRate = 44100,
            channels = 2,
            bitsPerSample = 16,
        )
        assertEquals(44, header.size)
        assertEquals("RIFF", String(header, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(header, 8, 4, Charsets.US_ASCII))
        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1036, buf.getInt(4))
        assertEquals(1.toShort(), buf.getShort(20)) // PCM
        assertEquals(2.toShort(), buf.getShort(22)) // stereo
        assertEquals(44100, buf.getInt(24))
        assertEquals(1000, buf.getInt(40))
    }

    @Test
    fun guideCatalogCoversAllThreeSectionsWithDescriptions() {
        assertEquals(listOf("Convert", "Tools", "Actions"), GuideCatalog.sections)
        GuideCatalog.sections.forEach { sec ->
            assertTrue("Missing guide entries for $sec", GuideCatalog.entries.any { it.section == sec })
        }
        GuideCatalog.entries.forEach { entry ->
            assertFalse("Blank guide name", entry.name.isBlank())
            assertFalse("Blank guide note for ${entry.name}", entry.note.isBlank())
        }
    }

    @Test
    fun appTourCoversAllPrimaryScreens() {
        assertEquals(6, AppTourCatalog.steps.size)
        AppTourCatalog.steps.forEach { step ->
            assertFalse("Blank tour title", step.title.isBlank())
            assertFalse("Blank tour description", step.description.isBlank())
        }
    }
}
