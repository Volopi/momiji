// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import org.junit.Assert.*
import org.junit.Test

class CropEditorControllerTest {
    private val editor = CropEditorController(1920, 1080, CropConfig.CENTER).apply { viewport(1000, 600) }
    private val r get() = editor.config.regions[editor.active]
    private val aspect get() = (r.right - r.left) * 1920 / ((r.bottom - r.top) * 1080)

    @Test fun panClampedAndSnapshotUnchanged() {
        val old = r
        editor.pan(old, -2f, 2f)
        assertEquals(0f, r.left, 0f)
        assertEquals(1f, r.bottom, .000001f)
        assertEquals(old.right - old.left, r.right, .000001f)
        assertTrue(old.left > 0)
    }

    @Test fun rectangleMatchesDestinationInEveryLayout() {
        for (layout in CropLayout.values()) {
            editor.layout(layout)
            editor.reset()
            editor.panes().forEachIndexed { index, pane ->
                editor.select(index)
                editor.resize(r, false, false, .5f, .2f)
                assertEquals(pane.width.toFloat() / pane.height, aspect, .00001f)
            }
        }
    }

    @Test fun circleIsSquareInSourcePixelsAtAllCorners() {
        editor.shape(CropShape.CIRCLE)
        for (corner in 0..3) {
            editor.resize(r, corner % 2 == 0, corner < 2, 2f, 2f)
            assertEquals(1f, aspect, .00001f)
            assertTrue(r.right - r.left >= .079999f && r.bottom - r.top >= .079999f)
        }
    }

    @Test fun freeformMovesOneEdgeAtATime() {
        editor.shape(CropShape.FREEFORM)
        val old = r
        editor.resize(old, true, true, -.5f, 0f)
        assertEquals(0f, r.left, 0f)
        assertEquals(old.top, r.top, .000001f)
        assertEquals(old.right, r.right, .000001f)
        editor.resize(r, false, false, -2f, -2f)
        assertEquals(.08f, r.right - r.left, .000001f)
        assertEquals(.08f, r.bottom - r.top, .000001f)
    }

    @Test fun savedAspectAdaptsToRecreatedSurface() {
        val restored = CropEditorController(1920, 1080, editor.config)
        restored.viewport(1920, 1080)
        val region = restored.config.regions.single()
        assertEquals(region.right - region.left, region.bottom - region.top, .000001f)
        val before = restored.config
        restored.viewport(1920, 1080)
        assertSame(before, restored.config)
    }

    @Test fun editOnlySelectedPane() {
        editor.layout(CropLayout.QUAD_4)
        val first = r
        editor.select(3)
        editor.pan(r, .1f, .1f)
        assertEquals(first, editor.config.regions.first())
        assertEquals(3, editor.active)
        editor.layout(CropLayout.SINGLE)
        assertEquals(0, editor.active)
    }
}
