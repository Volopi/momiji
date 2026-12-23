// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoCoordinateMapperTest {
    @Test fun fitRejectsBars() {
        val m = VideoCoordinateMapper(240f, 0f, 1920f, 1080f)
        assertEquals(0f, m.u(100f), 0f)
        assertEquals(.5f, m.u(1200f), 0f)
        assertEquals(1f, m.u(2350f), 0f)
        assertEquals(0f, VideoCoordinateMapper(0f, 120f, 1280f, 720f).v(90f), 0f)
    }

    @Test fun zoomRetainsClippedOffsets() {
        val m = VideoCoordinateMapper(-320f, -90f, 1920f, 1080f)
        assertEquals(1f/6, m.u(0f), .000001f)
        assertEquals(1f/12, m.v(0f), .000001f)
        assertEquals(-320f, m.x(0f), 0f)
    }

    @Test fun stretchUsesIndependentAxes() {
        val m = VideoCoordinateMapper(0f, 0f, 2400f, 1080f)
        assertEquals(.75f, m.u(1800f), 0f)
        assertEquals(.25f, m.v(270f), 0f)
    }

    @Test fun roundTripSubpixel() {
        val m = VideoCoordinateMapper(-181f, 42f, 2113f, 1189f)
        for (i in 0..1000) {
            val t = i / 1000f
            assertEquals(t, m.u(m.x(t)), .000001f)
            assertEquals(t, m.v(m.y(t)), .000001f)
        }
    }
}
