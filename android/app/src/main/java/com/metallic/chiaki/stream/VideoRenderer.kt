// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.stream

import android.opengl.GLSurfaceView
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Adapter for single-display shader rendering. */
class VideoRenderer(private val pipeline: VideoGlPipeline) : GLSurfaceView.Renderer {
    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) = pipeline.initialize()
    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) = pipeline.resize(width, height)
    override fun onDrawFrame(gl: GL10?) {
        pipeline.drawPrimary()
    }
}
