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

    @Test
    fun documentEngineWritesValidOoxmlDocx() {
        val baos = java.io.ByteArrayOutputStream()
        DocumentEngine.writeTextToDocx("Hello <World> & Friends\nLine 2", "notes.jpg", baos)
        val bytes = baos.toByteArray()
        assertTrue("DOCX must be non-empty", bytes.size > 100)
        val entries = mutableMapOf<String, String>()
        java.util.zip.ZipInputStream(bytes.inputStream()).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                entries[e.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
            }
        }
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        val docXml = entries["word/document.xml"] ?: error("Missing word/document.xml")
        assertTrue(docXml.contains("Hello &lt;World&gt; &amp; Friends"))
        assertTrue(docXml.contains("Line 2"))
        assertTrue(docXml.contains("notes"))
    }

    @Test
    fun visionQrPayloadsFormatWifiAndUpi() {
        val wifi = org.lemonn.android.engine.VisionEngine.buildWifiQrPayload("Home;Net", "p:ass", "WPA")
        assertEquals("WIFI:T:WPA;S:Home\\;Net;P:p\\:ass;;", wifi)
        val upi = org.lemonn.android.engine.VisionEngine.buildUpiQrPayload("raditya@upi", "Raditya", "250")
        assertTrue(upi.startsWith("upi://pay?pa=raditya%40upi"))
        assertTrue(upi.contains("am=250"))
        assertTrue(upi.contains("cu=INR"))
    }

    @Test
    fun toolSearchAndLocalizationWork() {
        val ocrHits = org.lemonn.android.ui.components.filterTools("docx")
        assertTrue(ocrHits.isNotEmpty())
        val trimHits = org.lemonn.android.ui.components.filterTools("20s")
        assertTrue(trimHits.size >= 2)
        val passportHits = org.lemonn.android.ui.components.filterTools("passport")
        assertTrue(passportHits.isNotEmpty())

        assertEquals("Convert", org.lemonn.android.ui.theme.stringsForLanguage("en").convert)
        assertEquals("మార్చండి", org.lemonn.android.ui.theme.stringsForLanguage("te").convert)
        assertEquals("कन्वर्ट", org.lemonn.android.ui.theme.stringsForLanguage("hi").convert)
    }

    @Test
    fun ocrEntityExtractionAndScoringWork() {
        val sample = "Invoice ₹1,250.50 from hello@lemonn.app call +91 9876543210 visit https://lemonn-p56s.onrender.com."
        val entities = org.lemonn.android.engine.VisionEngine.extractOcrEntities(sample)
        assertEquals(listOf("https://lemonn-p56s.onrender.com"), entities.urls)
        assertEquals(listOf("hello@lemonn.app"), entities.emails)
        assertTrue(entities.phones.any { it.contains("9876543210") })
        assertTrue(entities.amounts.any { it.contains("1,250.50") })
        assertTrue(
            org.lemonn.android.engine.VisionEngine.scoreOcrText("Clear readable text here") >
                org.lemonn.android.engine.VisionEngine.scoreOcrText(".."),
        )
    }

    @Test
    fun dataFormatEngineAndVaultHashWork() {
        val rawJson = """[{"name":"Lemonn","size":30},{"name":"OCR","size":12}]"""
        val pretty = org.lemonn.android.engine.DataFormatEngine.prettyPrintJson(rawJson)
        assertTrue(pretty.contains("\n"))
        val min = org.lemonn.android.engine.DataFormatEngine.minifyJson(pretty)
        assertFalse(min.contains("\n"))
        val csv = org.lemonn.android.engine.DataFormatEngine.jsonToCsv(rawJson)
        assertTrue(csv.startsWith("name,size"))
        assertTrue(csv.contains("Lemonn,30"))
        val backJson = org.lemonn.android.engine.DataFormatEngine.csvToJson(csv)
        assertTrue(backJson.contains("\"Lemonn\""))
        val yaml = org.lemonn.android.engine.DataFormatEngine.jsonToYaml("""{"app":"Lemonn","offline":true}""")
        assertTrue(yaml.contains("app: Lemonn"))
        assertTrue(yaml.contains("offline: true"))

        val salt = ByteArray(16) { it.toByte() }
        val h1 = org.lemonn.android.data.VaultManager.hashPin("1234", salt)
        val h2 = org.lemonn.android.data.VaultManager.hashPin("1234", salt)
        val h3 = org.lemonn.android.data.VaultManager.hashPin("5678", salt)
        assertEquals(h1, h2)
        assertFalse(h1 == h3)
    }

    @Test
    fun photoEditCropRatioPanAndResizeMathAreExact() {
        // Orientation swap on 90/270
        assertEquals(1200 to 800, org.lemonn.android.engine.ImageEngine.computeOrientedSize(1200, 800, 0))
        assertEquals(800 to 1200, org.lemonn.android.engine.ImageEngine.computeOrientedSize(1200, 800, 90))
        assertEquals(1200 to 800, org.lemonn.android.engine.ImageEngine.computeOrientedSize(1200, 800, 180))
        assertEquals(800 to 1200, org.lemonn.android.engine.ImageEngine.computeOrientedSize(1200, 800, -90))

        // 1:1 crop on landscape 1600×800 pans smoothly left -> center -> right
        val leftRect = org.lemonn.android.engine.ImageEngine.computeCropRect(1600, 800, org.lemonn.android.engine.CropPreset.SQUARE, offsetX = -1f)
        val midRect = org.lemonn.android.engine.ImageEngine.computeCropRect(1600, 800, org.lemonn.android.engine.CropPreset.SQUARE, offsetX = 0f)
        val rightRect = org.lemonn.android.engine.ImageEngine.computeCropRect(1600, 800, org.lemonn.android.engine.CropPreset.SQUARE, offsetX = 1f)
        assertEquals(0, leftRect[0])
        assertEquals(400, midRect[0])
        assertEquals(800, rightRect[0])
        assertEquals(800, midRect[2])
        assertEquals(800, midRect[3])

        // 4:5 portrait crop on 1000×1000 produces exact 800×1000
        val portRect = org.lemonn.android.engine.ImageEngine.computeCropRect(1000, 1000, org.lemonn.android.engine.CropPreset.PORTRAIT)
        assertEquals(800, portRect[2])
        assertEquals(1000, portRect[3])

        // Passport always outputs locked 413×531 px regardless of scale mode
        val passOut = org.lemonn.android.engine.ImageEngine.computeOutputSize(
            cropW = 700,
            cropH = 900,
            preset = org.lemonn.android.engine.CropPreset.PASSPORT,
            resizeMode = org.lemonn.android.engine.PhotoResizeMode.SCALE,
            scalePercent = 150,
        )
        assertEquals(413 to 531, passOut)

        // Exact W×H aspect lock uses active cropped ratio (4:5 = 0.8)
        assertEquals(1350, org.lemonn.android.engine.ImageEngine.computeAspectLockedHeight(1080, 4f / 5f))
        assertEquals(1080, org.lemonn.android.engine.ImageEngine.computeAspectLockedWidth(1350, 4f / 5f))

        // Scale % clamps cleanly and computes exact dimensions
        assertEquals(
            540 to 675,
            org.lemonn.android.engine.ImageEngine.computeOutputSize(
                cropW = 1080,
                cropH = 1350,
                preset = org.lemonn.android.engine.CropPreset.PORTRAIT,
                resizeMode = org.lemonn.android.engine.PhotoResizeMode.SCALE,
                scalePercent = 50,
            ),
        )

        // Default PhotoEditParams is unmodified and all 8 presets + 8 ratios exist
        val def = org.lemonn.android.engine.PhotoEditParams()
        assertFalse(def.isModified())
        assertEquals(8, org.lemonn.android.engine.CropPreset.entries.size)
        assertEquals(8, org.lemonn.android.engine.PhotoFilterPreset.entries.size)
        assertTrue(def.copy(cropPreset = org.lemonn.android.engine.CropPreset.STORY_9_16).isModified())
        assertTrue(def.copy(redactBoxes = listOf(org.lemonn.android.engine.RedactBox(0.1f, 0.1f, 0.2f, 0.2f))).activeEditTags().contains("1 blur"))
    }
}
