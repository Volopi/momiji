// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.SurfaceHolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Only this thread touches EGL. Neither window owns the decoder SurfaceTexture. */
class DualSurfaceRenderer(
    private val pipeline: VideoGlPipeline,
    private val cropShader: String,
    private val sourceWidth: Int,
    private val sourceHeight: Int,
    private val onPrimaryFailure: () -> Unit
) {
    private val thread = HandlerThread("Momiji video").apply { start() }
    private val handler = Handler(thread.looper)
    private val scheduled = AtomicBoolean()
    private val released = CountDownLatch(1)
    private var egl: EglCore? = null
    private lateinit var crops: CropRenderer
    private var initialized = false
    @Volatile private var closed = false
    @Volatile private var mirror = false
    val secondaryFrames = AtomicLong()

    private inner class Output {
        var holder: SurfaceHolder? = null
        var window: EGLSurface? = null
        var width = 0
        var height = 0

        fun clear() {
            window?.let { egl?.destroy(it) }
            window = null
            holder = null
        }

        fun attach(owner: SurfaceHolder, w: Int, h: Int) {
            if (holder !== owner) clear()
            holder = owner
            width = w
            height = h
            val core = egl ?: EglCore().also { egl = it }
            if (window == null) window = core.window(owner.surface)
            if (this === primary) {
                core.bind(checkNotNull(window))
                if (!initialized) {
                    pipeline.initialize()
                    // Compile before playback so the first toggle is only another draw.
                    crops = CropRenderer(pipeline, cropShader, sourceWidth, sourceHeight)
                    initialized = true
                }
                pipeline.resize(w, h)
            }
            requestRender()
        }
    }

    private val primary = Output()
    private val secondary = Output()

    fun watch(holder: SurfaceHolder, bottom: Boolean) {
        val output = if (bottom) secondary else primary
        holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = Unit

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                handler.post {
                    if (!closed && holder.surface.isValid && width >= 2 && height >= 2)
                        guarded(output) { output.attach(holder, width, height) }
                }
            }

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                // Android may reclaim the native window as soon as this callback returns.
                if (closed) {
                    released.await()
                    return
                }
                val done = CountDownLatch(1)
                if (handler.post {
                    try {
                        if (output.holder === holder) output.clear()
                    } finally {
                        done.countDown()
                    }
                }) done.await()
            }
        })
    }

    @Volatile private var crop = CropConfig.CENTER

    fun setCrop(value: CropConfig) {
        // Consume the latest draft on the next video frame. A 120 Hz touch stream
        // must not schedule extra primary swaps for a 60 Hz decoder.
        crop = value
    }

    fun setMirroring(enabled: Boolean) {
        if (mirror == enabled) return
        mirror = enabled
        if (enabled) requestRender()
    }

    private inline fun <T> guarded(output: Output, action: () -> T): T? {
        try {
            return action()
        } catch (e: RuntimeException) {
            Log.e("DualSurfaceRenderer", "Failed to render ${if (output === primary) "primary" else "secondary"}", e)
            output.clear()
            if (output === primary) onPrimaryFailure()
            return null
        }
    }

    private val render = Runnable {
        scheduled.set(false)
        val core = egl ?: return@Runnable
        val top = primary.window ?: return@Runnable
        if (closed || !initialized || pipeline.framesDelivered.get() == 0L) return@Runnable
        val texture = guarded(primary) {
            core.bind(top)
            val frame = pipeline.drawPrimary()
            core.swap(top)
            frame
        } ?: return@Runnable
        val bottom = secondary.window ?: return@Runnable
        if (!mirror || secondary.holder?.surface?.isValid != true) return@Runnable
        guarded(secondary) {
            core.bind(bottom)
            crops.draw(texture, secondary.width, secondary.height, crop)
            core.swap(bottom)
            secondaryFrames.incrementAndGet()
        }
    }

    fun requestRender() {
        if (!closed && scheduled.compareAndSet(false, true)) handler.post(render)
    }

    fun release(waitForWindows: Boolean = false) {
        if (closed) return
        closed = true
        handler.post {
            try {
                secondary.clear()
                primary.clear()
                pipeline.release()
                egl?.release()
            } finally {
                released.countDown()
                thread.quitSafely()
            }
        }
        if (waitForWindows) released.await()
    }
}
