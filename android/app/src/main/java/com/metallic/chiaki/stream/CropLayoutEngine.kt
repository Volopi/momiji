// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import kotlin.math.roundToInt

/** Pixel coordinates relative to the viewport's top left. Later panes paint over earlier ones. */
data class CropPane(val x: Int, val y: Int, val width: Int, val height: Int) {
    fun fit(aspect: Float): CropPane {
        val w = (height * aspect).roundToInt().coerceIn(1, width)
        val h = (width / aspect).roundToInt().coerceIn(1, height)
        return CropPane(x + (width - w) / 2, y + (height - h) / 2, w, h)
    }
}

object CropLayoutEngine {
    fun panes(config: CropConfig, width: Int, height: Int, sourceWidth: Int, sourceHeight: Int): List<CropPane> {
        require(width >= 2 && height >= 2 && sourceWidth > 0 && sourceHeight > 0)
        val full = CropPane(0, 0, width, height)
        val x = width / 2
        val y = height / 2
        val split = (width * .62f).roundToInt().coerceIn(1, width - 1)
        val side = minOf(width - split, height)
        val inset = CropPane(width - side, 0, side, side)
        val cells = when (config.layout) {
            CropLayout.SINGLE -> listOf(full)
            CropLayout.SPLIT_2 -> listOf(full.copy(width = x), CropPane(x, 0, width - x, height))
            CropLayout.ASYMMETRIC_2 -> listOf(full.copy(width = split), inset)
            CropLayout.QUAD_4 -> listOf(
                CropPane(0, 0, x, y), CropPane(x, 0, width - x, y),
                CropPane(0, y, x, height - y), CropPane(x, y, width - x, height - y)
            )
            CropLayout.PIP_CIRCLE -> listOf(full, inset)
        }
        return cells.mapIndexed { i, cell ->
            val region = config.regions[i]
            when (config.shape(i)) {
                CropShape.RECTANGLE -> cell
                CropShape.CIRCLE -> cell.fit(1f)
                CropShape.FREEFORM -> cell.fit(
                    sourceWidth * (region.right - region.left) / (sourceHeight * (region.bottom - region.top))
                )
            }
        }
    }
}
