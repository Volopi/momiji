// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.util.UUID

@JsonClass(generateAdapter = true)
internal data class CropFile(val version: Int, val presets: List<SavedCrop>)
@JsonClass(generateAdapter = true)
internal data class SavedCrop(val id: String, val name: String, val layout: String, val regions: List<SavedRegion>)
@JsonClass(generateAdapter = true)
internal data class SavedRegion(val left: Float, val top: Float, val right: Float, val bottom: Float, val shape: String)

data class CropPreset(val id: String, val name: String, val config: CropConfig)

/** JSON stays separate from the live editor draft. Default may be edited but never removed. */
class CropPresetStore(json: String?, activeId: String?) {
    private val adapter = Moshi.Builder().build().adapter(CropFile::class.java)
    private val entries = linkedMapOf(DEFAULT to CropPreset(DEFAULT, "Default", CropConfig.CENTER))
    val presets get() = entries.values.toList()
    var activeId = DEFAULT
        private set
    val active get() = entries.getValue(activeId)

    init {
        if (json != null) runCatching {
            val file = requireNotNull(adapter.fromJson(json))
            require(file.version == 1)
            val loaded = file.presets.map { item ->
                require(item.id.isNotBlank() && item.name.isNotBlank() && item.name.length <= 48)
                val layout = CropLayout.valueOf(item.layout)
                val regions = item.regions.map { r ->
                    val left = r.left.coerceIn(0f, 1f)
                    val top = r.top.coerceIn(0f, 1f)
                    val right = r.right.coerceIn(0f, 1f)
                    val bottom = r.bottom.coerceIn(0f, 1f)
                    require(right - left >= CropEditorController.MIN - .00001f &&
                        bottom - top >= CropEditorController.MIN - .00001f)
                    CropRegion(left, top, right, bottom, CropShape.valueOf(r.shape))
                }
                CropPreset(item.id, if (item.id == DEFAULT) "Default" else item.name, CropConfig(layout, regions))
            }
            require(loaded.distinctBy { it.id }.size == loaded.size)
            require(loaded.distinctBy { it.name.trim().lowercase() }.size == loaded.size)
            require(loaded.none { it.id != DEFAULT && it.name.trim().equals("Default", ignoreCase = true) })
            loaded.forEach { entries[it.id] = it }
        }
        if (activeId != null && entries.containsKey(activeId)) this.activeId = activeId
    }

    fun select(id: String) {
        require(id in entries)
        activeId = id
    }

    fun save(config: CropConfig) {
        entries[activeId] = active.copy(config = config)
    }

    fun named(name: String, config: CropConfig, create: Boolean): Boolean {
        val title = name.trim()
        if (!create && activeId == DEFAULT) return false
        if (title.isEmpty() || title.length > 48 || entries.values.any {
                (create || it.id != activeId) && it.name.equals(title, ignoreCase = true)
            }) return false
        val id = if (create) UUID.randomUUID().toString() else activeId
        entries[id] = CropPreset(id, title, config)
        select(id)
        return true
    }

    fun delete() {
        require(activeId != DEFAULT)
        entries.remove(activeId)
        select(DEFAULT)
    }

    fun json(): String = adapter.toJson(CropFile(1, entries.values.map { p ->
        SavedCrop(p.id, p.name, p.config.layout.name, p.config.regions.map { r ->
            SavedRegion(r.left, r.top, r.right, r.bottom, r.shape.name)
        })
    }))

    companion object { const val DEFAULT = "default" }
}
