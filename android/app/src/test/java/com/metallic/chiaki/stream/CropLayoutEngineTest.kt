// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import org.junit.Assert.*
import org.junit.Test

class CropLayoutEngineTest {
    private fun panes(layout: CropLayout, shape: CropShape = CropShape.RECTANGLE,
                      width: Int = 1000, height: Int = 600): List<CropPane> {
        val regions = List(layout.count) { CropRegion(0f, 0f, 1f, 1f, shape) }
        return CropLayoutEngine.panes(CropConfig(layout, regions), width, height, 1920, 1080)
    }

    @Test fun centeredDefaultFillsViewport() {
        assertEquals(CropRegion(.25f, .25f, .75f, .75f), CropConfig.CENTER.regions.single())
        assertEquals(CropPane(0, 0, 1000, 600), panes(CropLayout.SINGLE).single())
    }

    @Test fun splitAndGridCoverOddPixels() {
        for (layout in listOf(CropLayout.SPLIT_2, CropLayout.QUAD_4)) {
            val cells = panes(layout, width = 999, height = 601)
            assertEquals(999 * 601, cells.sumOf { it.width * it.height })
            assertEquals(499, cells[1].x)
            assertEquals(500, cells[1].width)
        }
    }

    @Test fun floatingInsetAndAsymmetricPane() {
        val right = CropPane(620, 0, 380, 380)
        assertEquals(listOf(CropPane(0, 0, 620, 600), right), panes(CropLayout.ASYMMETRIC_2))
        assertEquals(listOf(CropPane(0, 0, 1000, 600), right), panes(CropLayout.PIP_CIRCLE))
    }

    @Test fun fitAndCircleAreCentered() {
        assertEquals(CropPane(200, 0, 600, 600), panes(CropLayout.SINGLE, CropShape.CIRCLE).single())
        assertEquals(CropPane(0, 18, 1000, 563), panes(CropLayout.SINGLE, CropShape.FREEFORM).single())
    }

    @Test fun pipOverridesInsetShapeAndSnapshotsInput() {
        val source = MutableList(2) { CropRegion(0f, 0f, 1f, 1f, CropShape.FREEFORM) }
        val config = CropConfig(CropLayout.PIP_CIRCLE, source)
        source.clear()
        assertEquals(CropShape.FREEFORM, config.shape(0))
        assertEquals(CropShape.CIRCLE, config.shape(1))
        assertEquals(CropPane(620, 0, 380, 380), CropLayoutEngine.panes(config, 1000, 600, 1920, 1080)[1])
    }

    @Test fun freeformUsesCroppedPixelAspect() {
        val region = CropRegion(.25f, 0f, .75f, 1f, CropShape.FREEFORM)
        val config = CropConfig(CropLayout.SINGLE, listOf(region))
        assertEquals(CropPane(180, 0, 640, 720), CropLayoutEngine.panes(config, 1000, 720, 1280, 720).single())
    }

    @Test fun editorOverlayUsesSamePanesAsRenderer() {
        for (layout in CropLayout.values()) {
            val editor = CropEditorController(1920, 1080, CropConfig.CENTER)
            editor.viewport(1081, 713)
            editor.layout(layout)
            for (shape in CropShape.values()) {
                editor.shape(shape)
                assertEquals(CropLayoutEngine.panes(editor.config, 1081, 713, 1920, 1080), editor.panes())
                for (pane in editor.panes()) {
                    assertTrue(pane.x >= 0 && pane.y >= 0)
                    assertTrue(pane.x + pane.width <= 1081 && pane.y + pane.height <= 713)
                }
            }
        }
    }

    @Test fun invalidInputRejected() {
        assertThrows(IllegalArgumentException::class.java) { CropRegion(-.1f, 0f, 1f, 1f) }
        assertThrows(IllegalArgumentException::class.java) { CropRegion(0f, 1f, 1f, 1f) }
        assertThrows(IllegalArgumentException::class.java) { CropConfig(CropLayout.QUAD_4, emptyList()) }
    }
}
