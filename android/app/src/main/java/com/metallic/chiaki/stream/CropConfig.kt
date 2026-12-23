// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

enum class CropLayout(val count: Int) {
    SINGLE(1), SPLIT_2(2), ASYMMETRIC_2(2), QUAD_4(4), PIP_CIRCLE(2)
}

enum class CropShape { RECTANGLE, CIRCLE, FREEFORM }

/** Normalized source video edges, measured from the top left. */
data class CropRegion(
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val shape: CropShape = CropShape.RECTANGLE
) {
    init {
        require(left >= 0f && top >= 0f && right <= 1f && bottom <= 1f &&
            right > left && bottom > top)
    }
}

class CropConfig(val layout: CropLayout, regions: List<CropRegion>) {
    val regions: List<CropRegion> = java.util.Collections.unmodifiableList(regions.toList())

    init { require(this.regions.size == layout.count) }

    fun shape(index: Int): CropShape =
        if (layout == CropLayout.PIP_CIRCLE && index == 1) CropShape.CIRCLE else regions[index].shape

    companion object {
        val CENTER = CropConfig(CropLayout.SINGLE, listOf(CropRegion(.25f, .25f, .75f, .75f)))
    }
}
