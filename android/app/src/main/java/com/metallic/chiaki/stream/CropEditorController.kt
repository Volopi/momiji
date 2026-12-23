// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import kotlin.math.max
import kotlin.math.min

/** Main-thread draft. Gestures always use their initial region to avoid incremental rounding. */
class CropEditorController(
    private val sourceWidth: Int, private val sourceHeight: Int, initial: CropConfig
) {
    var config = initial
        private set
    var active = 0
        private set
    var editing = false
    private var width = sourceWidth
    private var height = sourceHeight
    private var measured = false

    fun viewport(w: Int, h: Int) {
        if (w < 2 || h < 2 || (measured && width == w && height == h)) return
        measured = true
        width = w
        height = h
        constrain()
    }

    fun panes() = CropLayoutEngine.panes(config, width, height, sourceWidth, sourceHeight)

    fun select(index: Int) {
        require(index in config.regions.indices)
        active = index
    }

    fun load(value: CropConfig) {
        config = value
        active = 0
        constrain()
    }

    fun layout(layout: CropLayout) {
        if (layout == config.layout) return
        val defaults = defaults(layout)
        load(CropConfig(layout, List(layout.count) { config.regions.getOrNull(it) ?: defaults.regions[it] }))
    }

    private fun defaults(layout: CropLayout): CropConfig {
        if (layout == CropLayout.SINGLE) return CropConfig.CENTER
        return CropConfig(layout, List(layout.count) { i ->
            val x = if (i % 2 == 0) .25f else .75f
            val y = if (layout.count == 2) .5f else if (i < 2) .25f else .75f
            CropRegion(x - .18f, y - .18f, x + .18f, y + .18f)
        })
    }

    fun reset() = load(defaults(config.layout))

    fun shape(shape: CropShape) {
        replace(config.regions[active].copy(shape = shape))
        constrain()
    }

    // Locked aspect in normalized video units, not screen pixels.
    private fun ratio(i: Int, pane: CropPane): Float? = when (config.shape(i)) {
        CropShape.FREEFORM -> null
        CropShape.CIRCLE -> sourceHeight.toFloat() / sourceWidth
        CropShape.RECTANGLE -> pane.width.toFloat() / pane.height * sourceHeight / sourceWidth
    }

    private fun constrain() {
        val cells = panes()
        config = CropConfig(config.layout, config.regions.mapIndexed { i, r ->
            val aspect = ratio(i, cells[i])
            val w = r.right - r.left
            val h = r.bottom - r.top
            val size = dimensions(w, h, aspect, 1f, 1f)
            positioned(r, (r.left + r.right - size.first) / 2, (r.top + r.bottom - size.second) / 2,
                size.first, size.second)
        })
    }

    private fun dimensions(w: Float, h: Float, aspect: Float?, maxW: Float, maxH: Float): Pair<Float, Float> {
        if (aspect == null) return w.coerceIn(MIN, maxW.coerceAtLeast(MIN)) to
            h.coerceIn(MIN, maxH.coerceAtLeast(MIN))
        // Project the dragged corner onto the locked diagonal. Keep the opposite corner fixed.
        val minH = max(MIN, MIN / aspect)
        val limit = min(maxH, maxW / aspect)
        val height = ((aspect * w + h) / (aspect * aspect + 1f))
            .coerceIn(minH, max(minH, limit)).coerceAtMost(min(1f, 1f / aspect))
        return min(1f, height * aspect) to height
    }

    private fun positioned(r: CropRegion, x: Float, y: Float, w: Float, h: Float): CropRegion {
        val left = x.coerceIn(0f, 1f - w)
        val top = y.coerceIn(0f, 1f - h)
        return r.copy(left = left, top = top, right = min(1f, left + w), bottom = min(1f, top + h))
    }

    private fun replace(region: CropRegion) {
        config = CropConfig(config.layout, config.regions.toMutableList().also { it[active] = region })
    }

    fun pan(r: CropRegion, dx: Float, dy: Float) =
        replace(positioned(r, r.left + dx, r.top + dy, r.right - r.left, r.bottom - r.top))

    fun resize(r: CropRegion, left: Boolean, top: Boolean, dx: Float, dy: Float) {
        val anchorX = if (left) r.right else r.left
        val anchorY = if (top) r.bottom else r.top
        val (w, h) = dimensions(r.right - r.left + (if (left) -dx else dx),
            r.bottom - r.top + (if (top) -dy else dy), ratio(active, panes()[active]),
            if (left) anchorX else 1f - anchorX, if (top) anchorY else 1f - anchorY)
        replace(positioned(r, if (left) anchorX - w else anchorX, if (top) anchorY - h else anchorY, w, h))
    }

    companion object { const val MIN = .08f }
}
