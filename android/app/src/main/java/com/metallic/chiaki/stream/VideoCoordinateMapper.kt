// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

/** Full measured view bounds in editor pixels. Zoom may put the origin outside the screen. */
class VideoCoordinateMapper(val left: Float, val top: Float, val width: Float, val height: Float) {
    init { require(width > 0 && height > 0) }
    fun x(u: Float) = left + u * width
    fun y(v: Float) = top + v * height
    fun u(x: Float) = ((x - left) / width).coerceIn(0f, 1f)
    fun v(y: Float) = ((y - top) / height).coerceIn(0f, 1f)
}
