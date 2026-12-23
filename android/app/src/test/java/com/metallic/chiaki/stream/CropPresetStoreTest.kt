// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import org.junit.Assert.*
import org.junit.Test

class CropPresetStoreTest {
    private val store = CropPresetStore(null, null)
    private val split = CropConfig(CropLayout.SPLIT_2, listOf(
        CropRegion(0f, 0f, .3f, .4f, CropShape.CIRCLE),
        CropRegion(.5f, .5f, 1f, 1f, CropShape.FREEFORM)
    ))

    @Test fun jsonRoundTrip() {
        assertTrue(store.named("FC 25", split, true))
        val restored = CropPresetStore(store.json(), store.activeId)
        assertEquals("FC 25", restored.active.name)
        assertEquals(split.layout, restored.active.config.layout)
        assertEquals(split.regions, restored.active.config.regions)
    }

    @Test fun clampExternalBounds() {
        store.save(split)
        val json = store.json().replace("\"left\":0.0", "\"left\":-0.3")
            .replace("\"right\":1.0", "\"right\":1.2")
        assertTrue(json.contains("-0.3"))
        assertEquals(split.regions, CropPresetStore(json, null).active.config.regions)
    }

    @Test fun corruptionReturnsUsableDefault() {
        store.named("Test", split, true)
        for (bad in listOf("{", "null", store.json().replace("SPLIT_2", "UNKNOWN"),
            store.json().replace("\"version\":1", "\"version\":3"), store.json().replace("FREEFORM", "X"))) {
            val restored = CropPresetStore(bad, store.activeId)
            assertEquals(CropPresetStore.DEFAULT, restored.activeId)
            assertEquals(CropConfig.CENTER.regions, restored.active.config.regions)
        }
    }

    @Test fun createRenameOverwriteSwitchAndDelete() {
        assertFalse(store.named(" ", split, true))
        assertFalse(store.named("default", split, true))
        assertTrue(store.named("GTA V", split, true))
        val id = store.activeId
        assertTrue(store.named("New name", CropConfig.CENTER, false))
        assertEquals(id, store.activeId)
        assertEquals("New name", store.active.name)
        assertEquals(CropLayout.SINGLE, store.active.config.layout)
        store.save(split)
        store.select(CropPresetStore.DEFAULT)
        store.select(id)
        assertEquals(split, store.active.config)
        store.delete()
        assertEquals(1, store.presets.size)
        assertThrows(IllegalArgumentException::class.java) { store.delete() }
    }
}
