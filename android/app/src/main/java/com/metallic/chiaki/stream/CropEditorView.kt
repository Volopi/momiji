// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/** Shared frame drawing and hit testing. The presentation uses the actual GPU destination panes. */
class CropEditorView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val dash = DashPathEffect(floatArrayOf(7 * dp, 5 * dp), 0f)
    private val videoOrigin = IntArray(2)
    private val editorOrigin = IntArray(2)
    private lateinit var editor: CropEditorController
    private var video: View? = null
    private var changed: () -> Unit = {}
    private var gesture: Drag? = null
    private data class Drag(val pane: Int, val region: CropRegion, val corner: Int,
                            val x: Float, val y: Float, val mapping: VideoCoordinateMapper)

    fun bind(controller: CropEditorController, primary: View?, onChange: () -> Unit) {
        editor = controller
        video = primary
        changed = onChange
        primary?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            gesture = null
            invalidate()
        }
    }

    private fun mapping(): VideoCoordinateMapper? {
        val view = video ?: return null
        if (view.width <= 0 || view.height <= 0) return null
        view.getLocationInWindow(videoOrigin)
        getLocationInWindow(editorOrigin)
        return VideoCoordinateMapper((videoOrigin[0] - editorOrigin[0]).toFloat(),
            (videoOrigin[1] - editorOrigin[1]).toFloat(), view.width.toFloat(), view.height.toFloat())
    }

    private fun frames(map: VideoCoordinateMapper?): List<RectF> {
        if (video == null) return editor.panes().map {
            RectF(it.x.toFloat(), it.y.toFloat(), (it.x + it.width).toFloat(), (it.y + it.height).toFloat())
        }
        if (map == null) return emptyList()
        return editor.config.regions.map { RectF(map.x(it.left), map.y(it.top), map.x(it.right), map.y(it.bottom)) }
    }

    // Circle handles lie on the four diagonals of the actual outline.
    private fun handle(r: RectF, i: Int, corner: Int): Pair<Float, Float> {
        val radius = if (editor.config.shape(i) == CropShape.CIRCLE) .3535534f else .5f
        return (r.centerX() + r.width() * radius * (if (corner % 2 == 0) -1 else 1)) to
            (r.centerY() + r.height() * radius * (if (corner < 2) -1 else 1))
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) gesture = null
    }

    override fun onDraw(canvas: Canvas) {
        if (!::editor.isInitialized) return
        val frames = frames(mapping())
        val top = video != null
        // Draw active last on the source, but keep the PiP inset above pane 1 below.
        val order = if (top) frames.indices.sortedBy { it == editor.active } else frames.indices.toList()
        for (i in order) {
            val r = frames[i]
            val active = i == editor.active
            val blue = !top && active
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp * (if (active) 2.5f else 1.4f)
            paint.color = if (blue) 0xff50adff.toInt() else Color.WHITE
            paint.pathEffect = if (top && !active) dash else null
            paint.setShadowLayer(3 * dp, 0f, 0f, Color.BLACK)
            val outline = RectF(r)
            if (!top) outline.inset(paint.strokeWidth / 2, paint.strokeWidth / 2)
            fun border() {
                if (editor.config.shape(i) == CropShape.CIRCLE) canvas.drawOval(outline, paint)
                else canvas.drawRect(outline, paint)
            }
            if (blue) {
                for (stroke in 3 downTo 1) {
                    paint.alpha = 35
                    paint.strokeWidth = (3 + 4 * stroke) * dp
                    border()
                }
                paint.alpha = 255
                paint.strokeWidth = 3 * dp
            }
            border()
            paint.pathEffect = null
            paint.style = Paint.Style.FILL
            if (top && active) repeat(4) {
                val (x, y) = handle(r, i, it)
                canvas.drawCircle(x, y, 7 * dp, paint)
            }
            paint.textSize = (if (top) 22 else 34) * dp
            paint.isFakeBoldText = true
            paint.color = Color.WHITE
            paint.setShadowLayer(4 * dp, 0f, dp, Color.BLACK)
            canvas.drawText((i + 1).toString(), r.centerX(), r.centerY() - (paint.ascent() + paint.descent()) / 2, paint)
            paint.clearShadowLayer()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!::editor.isInitialized || !editor.editing) return true
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gesture = null
                val map = mapping()
                val rects = frames(map)
                val active = editor.active
                val r = rects.getOrNull(active) ?: return true
                val corner = if (map == null) null else (0..3).minByOrNull {
                    val (hx, hy) = handle(r, active, it)
                    (hx - x) * (hx - x) + (hy - y) * (hy - y)
                }?.takeIf {
                    val (hx, hy) = handle(r, active, it)
                    abs(hx - x) <= 24 * dp && abs(hy - y) <= 24 * dp &&
                        (abs(x - r.centerX()) > r.width() * .18f || abs(y - r.centerY()) > r.height() * .18f)
                }
                fun hit(index: Int, margin: Float): Boolean {
                    val box = rects[index]
                    val u = abs(x - box.centerX()) / (box.width() / 2 + margin)
                    val v = abs(y - box.centerY()) / (box.height() / 2 + margin)
                    return if (editor.config.shape(index) == CropShape.CIRCLE) u*u + v*v <= 1f
                        else u <= 1f && v <= 1f
                }
                val candidates = rects.indices.reversed()
                val pane = when {
                    corner != null -> active
                    map == null -> candidates.firstOrNull { hit(it, 0f) }
                    else -> candidates.firstOrNull { it != active &&
                        ((abs(x - rects[it].centerX()) < 15 * dp && abs(y - rects[it].centerY()) < 15 * dp) ||
                            (hit(it, 6 * dp) && !hit(it, -minOf(6 * dp, rects[it].width()/4, rects[it].height()/4)))) }
                        ?: active.takeIf { hit(it, 0f) } ?: candidates.firstOrNull { hit(it, 0f) }
                } ?: return true
                editor.select(pane)
                if (map != null) gesture = Drag(pane, editor.config.regions[pane], corner ?: -1, x, y, map)
                changed()
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val drag = gesture ?: return true
                if (event.actionMasked == MotionEvent.ACTION_UP) gesture = null
                if (editor.active != drag.pane || drag.pane !in editor.config.regions.indices) return true
                val dx = drag.mapping.u(x) - drag.mapping.u(drag.x)
                val dy = drag.mapping.v(y) - drag.mapping.v(drag.y)
                if (dx == 0f && dy == 0f && editor.config.regions[drag.pane] == drag.region) return true
                if (drag.corner < 0) editor.pan(drag.region, dx, dy)
                else editor.resize(drag.region, drag.corner % 2 == 0, drag.corner < 2, dx, dy)
                changed()
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> gesture = null
        }
        return true
    }
}
