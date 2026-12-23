// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import android.opengl.EGL14.*
import android.opengl.EGLConfig
import android.opengl.EGLSurface
import android.view.Surface

/** Confined to the video thread. Window lifetimes are independent of the GLES context. */
internal class EglCore {
    private val display = eglGetDisplay(EGL_DEFAULT_DISPLAY)
    private val config: EGLConfig
    private val context: android.opengl.EGLContext

    init {
        val version = IntArray(2)
        check(eglInitialize(display, version, 0, version, 1)) { errorMessage() }
        val configs = arrayOfNulls<EGLConfig>(1)
        val attributes = intArrayOf(
            EGL_SURFACE_TYPE, EGL_WINDOW_BIT,
            EGL_RENDERABLE_TYPE, 0x40, // EGL_OPENGL_ES3_BIT_KHR
            EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
            EGL_NONE
        )
        check(eglChooseConfig(display, attributes, 0, configs, 0, 1, IntArray(1), 0)) { errorMessage() }
        config = checkNotNull(configs[0])
        context = eglCreateContext(display, config, EGL_NO_CONTEXT,
            intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE), 0)
        check(context != EGL_NO_CONTEXT) { errorMessage() }
    }

    fun window(surface: Surface): EGLSurface {
        val result = eglCreateWindowSurface(display, config, surface, intArrayOf(EGL_NONE), 0)
        check(result != EGL_NO_SURFACE) { errorMessage() }
        return result
    }

    fun bind(window: EGLSurface) {
        check(eglMakeCurrent(display, window, window, context)) { errorMessage() }
    }

    fun swap(window: EGLSurface) {
        check(eglSwapBuffers(display, window)) { errorMessage() }
    }

    private fun unbind() = eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)

    fun destroy(window: EGLSurface) {
        if (eglGetCurrentSurface(EGL_DRAW) == window) unbind()
        eglDestroySurface(display, window)
    }

    fun release() {
        unbind()
        eglDestroyContext(display, context)
        eglReleaseThread()
        eglTerminate(display)
    }

    private fun errorMessage() = "EGL error 0x${eglGetError().toString(16)}"
}
