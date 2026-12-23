// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import android.opengl.GLES30.*

class CropRenderer(
    private val pipeline: VideoGlPipeline, shader: String,
    private val sourceWidth: Int, private val sourceHeight: Int
) {
    private val program = pipeline.effectProgram(shader)
    private val region = program.uniformLoc("u_Region")
    private val circle = program.uniformLoc("u_Circle")
    private var lastConfig: CropConfig? = null
    private var lastWidth = 0
    private var lastHeight = 0
    private var panes = emptyList<CropPane>()

    fun draw(texture: Int, width: Int, height: Int, config: CropConfig) {
        if (config !== lastConfig || width != lastWidth || height != lastHeight) {
            panes = CropLayoutEngine.panes(config, width, height, sourceWidth, sourceHeight)
            lastConfig = config
            lastWidth = width
            lastHeight = height
        }
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glClear(GL_COLOR_BUFFER_BIT)
        glUseProgram(program.id)
        glActiveTexture(GL_TEXTURE0)
        glBindTexture(GL_TEXTURE_2D, texture)
        glEnable(GL_BLEND)
        glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
        panes.forEachIndexed { index, pane ->
            val r = config.regions[index]
            val round = config.shape(index) == CropShape.CIRCLE
            glViewport(pane.x, height - pane.y - pane.height, pane.width, pane.height)
            glUniform4f(region, r.left, r.top, r.right, r.bottom)
            glUniform1i(circle, if (round) 1 else 0)
            pipeline.drawQuad(program)
        }
        glDisable(GL_BLEND)
    }
}
