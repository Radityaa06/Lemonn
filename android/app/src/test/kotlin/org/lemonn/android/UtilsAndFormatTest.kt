// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android

import org.lemonn.android.model.CircleMode
import org.lemonn.android.model.FileCategory
import org.lemonn.android.model.SliceCatalog
import org.lemonn.android.model.formatFileSize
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
        // Verify every subfolder also exposes 6 valid slices with direct actions
        for (sub in org.lemonn.android.model.SliceSubfolder.entries) {
            val slices = SliceCatalog.slicesForCategory(CircleMode.CONVERT, null, sub)
            assertEquals("Expected 6 slices for CONVERT/$sub", 6, slices.size)
            slices.filter { it.enabled }.forEach { slice ->
                assertTrue("Subfolder slice ${slice.id} missing action", slice.action != null)
            }
        }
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
