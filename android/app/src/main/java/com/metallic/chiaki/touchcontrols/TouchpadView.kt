// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.touchcontrols

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.metallic.chiaki.R
import com.metallic.chiaki.lib.ControllerState
import io.reactivex.Observable
import io.reactivex.subjects.BehaviorSubject
import io.reactivex.subjects.Subject
import kotlin.math.max

class TouchpadView @JvmOverloads constructor(
	context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr)
{
	companion object
	{
		private const val BUTTON_PRESS_MAX_MOVE_DIST_DP = 32.0f
		private const val SHORT_BUTTON_PRESS_DURATION_MS = 200L
		private const val BUTTON_HOLD_DELAY_MS = 500L
	}

	private val haptics = ButtonHaptics(context)

	private val drawableIdle: Drawable?
	private val drawablePressed: Drawable?

	private val state: ControllerState = ControllerState()

	inner class Touch(
		val stateId: UByte,
		private val startX: Float,
		private val startY: Float)
	{
		var lifted = false // will be true but touch still in list when only relevant for short touch
		private var maxDist: Float = 0.0f
		val moveInsignificant: Boolean get() = maxDist < BUTTON_PRESS_MAX_MOVE_DIST_DP

		fun onMove(x: Float, y: Float)
		{
			val d = (Vector(x, y) - Vector(startX, startY)).length / resources.displayMetrics.density
			maxDist = max(d, maxDist)
		}

		val startButtonHoldRunnable = Runnable {
			if(!moveInsignificant || buttonHeld)
				return@Runnable
			haptics.trigger(true)
			state.buttons = state.buttons or ControllerState.BUTTON_TOUCHPAD
			buttonHeld = true
			triggerStateChanged()
		}
	}
	private val pointerTouches = mutableMapOf<Int, Touch>()

	private val stateSubject: Subject<ControllerState>
		= BehaviorSubject.create<ControllerState>().also { it.onNext(state) }
	val controllerState: Observable<ControllerState> get() = stateSubject

	private var shortPressingTouches = listOf<Touch>()
	private val shortButtonPressLiftRunnable = Runnable {
		state.buttons = state.buttons and ControllerState.BUTTON_TOUCHPAD.inv()
		shortPressingTouches.forEach {
			state.stopTouch(it.stateId)
		}
		shortPressingTouches = listOf()
		triggerStateChanged()
	}

	private var buttonHeld = false

	init
	{
		context.theme.obtainStyledAttributes(attrs, R.styleable.TouchpadView, 0, 0).apply {
			drawableIdle = getDrawable(R.styleable.TouchpadView_drawableIdle)
			drawablePressed = getDrawable(R.styleable.TouchpadView_drawablePressed)
			recycle()
		}
		isClickable = true
	}

	// Visual contacts are independent of controller slots and gesture recognition.
	private class Contact(var x: Float, var y: Float) {
		var released = 0L
		val trail = ArrayDeque<Sample>()
	}
	private data class Sample(val x: Float, val y: Float, val time: Long)
	private val contacts = mutableMapOf<Int, Contact>()
	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val dp = resources.displayMetrics.density
	private var mirror = false
	private var tint = .08f
	private var startedAt = 0L
	private var pressedAt = 0L

	fun setMirrorOverlay(enabled: Boolean, opacity: Float) {
		mirror = enabled
		tint = opacity
		contacts.clear()
		pressedAt = 0L
		invalidate()
	}

	private fun track(event: MotionEvent) {
		val now = SystemClock.uptimeMillis()
		if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
			contacts.values.forEach { if (it.released == 0L) it.released = now }
		} else {
			if (contacts.isEmpty()) startedAt = now
			for (i in 0 until event.pointerCount) {
				val id = event.getPointerId(i)
				val x = event.getX(i)
				val y = event.getY(i)
				val c = contacts[id]?.takeIf { it.released == 0L } ?: Contact(x, y).also { contacts[id] = it }
				if (c.x != x || c.y != y) {
					if (c.trail.size >= 8) c.trail.removeFirst()
					c.trail.addLast(Sample(c.x, c.y, now))
					c.x = x
					c.y = y
				}
				if (i == event.actionIndex && (event.actionMasked == MotionEvent.ACTION_UP ||
						event.actionMasked == MotionEvent.ACTION_POINTER_UP)) c.released = now
			}
		}
		invalidate()
	}

	private fun drawOverlay(canvas: Canvas) {
		val now = SystemClock.uptimeMillis()
		fun strength(c: Contact) = if (c.released == 0L) 1f else
			(1f - (now - c.released) / 480f).coerceIn(0f, 1f)
		val iterator = contacts.values.iterator()
		var active = 0f
		while (iterator.hasNext()) {
			val amount = strength(iterator.next())
			if (amount <= 0f) iterator.remove() else active = max(active, amount)
		}
		active *= ((now - startedAt + 16) / 70f).coerceAtMost(1f)
		paint.style = Paint.Style.FILL
		paint.color = android.graphics.Color.BLACK
		paint.alpha = (255 * (tint + (.32f - tint) * active)).toInt()
		canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 28 * dp, 28 * dp, paint)
		paint.style = Paint.Style.STROKE
		paint.strokeWidth = 2 * dp
		paint.color = android.graphics.Color.WHITE
		paint.alpha = (24 + 180 * active).toInt()
		canvas.drawRoundRect(dp, dp, width - dp, height - dp, 28 * dp, 28 * dp, paint)
		val pressed = state.buttons and ControllerState.BUTTON_TOUCHPAD != 0U
		if (pressed && pressedAt == 0L) pressedAt = now
		if (!pressed) pressedAt = 0L
		for (c in contacts.values) {
			val a = strength(c)
			while (c.trail.isNotEmpty() && now - c.trail.first().time >= 140) c.trail.removeFirst()
			paint.style = Paint.Style.FILL
			for (sample in c.trail) {
				val fade = 1f - (now - sample.time) / 140f
				paint.alpha = (50 * a * fade).toInt()
				canvas.drawCircle(sample.x, sample.y, 9 * dp * fade, paint)
			}
			paint.style = Paint.Style.STROKE
			for (layer in 3 downTo 0) {
				paint.strokeWidth = (2 + layer * 4) * dp
				paint.alpha = ((if (layer == 0) 225 else 22) * a).toInt()
				canvas.drawCircle(c.x, c.y, 18 * dp, paint)
			}
			if (pressed) {
				val phase = ((now - pressedAt) % 500) / 500f
				paint.alpha = (220 * a * (1 - phase)).toInt()
				canvas.drawCircle(c.x, c.y, (22 + 20 * phase) * dp, paint)
			}
		}
		if (contacts.isNotEmpty()) postInvalidateOnAnimation()
	}

	override fun onDraw(canvas: Canvas)
	{
		super.onDraw(canvas)
		if (mirror) return drawOverlay(canvas)
		if(pointerTouches.values.find { !it.lifted } == null)
			return
		val drawable = if(state.buttons and ControllerState.BUTTON_TOUCHPAD != 0U) drawablePressed else drawableIdle
		drawable?.setBounds(paddingLeft, paddingTop, width - paddingRight, height - paddingBottom)
		drawable?.draw(canvas)
	}

	private fun touchX(event: MotionEvent, index: Int): UShort =
		maxOf(0U.toUShort(), minOf((ControllerState.TOUCHPAD_WIDTH - 1u).toUShort(),
			(ControllerState.TOUCHPAD_WIDTH.toFloat() * event.getX(index) / width.toFloat()).toUInt().toUShort()))

	private fun touchY(event: MotionEvent, index: Int): UShort =
		maxOf(0U.toUShort(), minOf((ControllerState.TOUCHPAD_HEIGHT - 1u).toUShort(),
			(ControllerState.TOUCHPAD_HEIGHT.toFloat() * event.getY(index) / height.toFloat()).toUInt().toUShort()))

	override fun onTouchEvent(event: MotionEvent): Boolean
	{
		if (mirror) track(event)
		when(event.actionMasked)
		{
			MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
				state.startTouch(touchX(event, event.actionIndex), touchY(event, event.actionIndex))?.let {
					haptics.trigger()
					val touch = Touch(it, event.getX(event.actionIndex), event.getY(event.actionIndex))
					pointerTouches[event.getPointerId(event.actionIndex)] = touch
					if(!buttonHeld)
						postDelayed(touch.startButtonHoldRunnable, BUTTON_HOLD_DELAY_MS)
					triggerStateChanged()
				}
			}
			MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
				pointerTouches.remove(event.getPointerId(event.actionIndex))?.let {
					removeCallbacks(it.startButtonHoldRunnable)
					// A finger the system cancelled (e.g. a palm) is not a tap
					val cancelled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
						event.flags and MotionEvent.FLAG_CANCELED != 0
					when
					{
						cancelled && !buttonHeld -> state.stopTouch(it.stateId)
						buttonHeld ->
						{
							buttonHeld = false
							state.buttons = state.buttons and ControllerState.BUTTON_TOUCHPAD.inv()
							state.stopTouch(it.stateId)
						}
						it.moveInsignificant -> triggerShortButtonPress(it)
						else -> state.stopTouch(it.stateId)
					}
					triggerStateChanged()
				}
			}
			MotionEvent.ACTION_MOVE -> {
				// Every finger's own position: actionIndex is always 0 on a move
				var changed = false
				pointerTouches.forEach { (pointerId, touch) ->
					val index = event.findPointerIndex(pointerId)
					if(index >= 0)
					{
						touch.onMove(event.getX(index), event.getY(index))
						if(state.setTouchPos(touch.stateId, touchX(event, index), touchY(event, index)))
							changed = true
					}
				}
				if(changed)
					triggerStateChanged()
			}
			// The system took the touches away (a gesture, a screenshot)
			MotionEvent.ACTION_CANCEL -> releaseAllTouches()
		}
		return true
	}

	fun cancelInput() {
		contacts.clear()
		releaseAllTouches()
		invalidate()
	}

	private fun releaseAllTouches()
	{
		if(pointerTouches.isEmpty() && shortPressingTouches.isEmpty() && !buttonHeld)
			return
		pointerTouches.values.forEach {
			removeCallbacks(it.startButtonHoldRunnable)
			state.stopTouch(it.stateId)
		}
		pointerTouches.clear()
		removeCallbacks(shortButtonPressLiftRunnable)
		shortPressingTouches.forEach { state.stopTouch(it.stateId) }
		shortPressingTouches = listOf()
		buttonHeld = false
		state.buttons = state.buttons and ControllerState.BUTTON_TOUCHPAD.inv()
		triggerStateChanged()
	}

	private fun triggerShortButtonPress(touch: Touch)
	{
		shortPressingTouches = shortPressingTouches + listOf(touch)
		removeCallbacks(shortButtonPressLiftRunnable)
		state.buttons = state.buttons or ControllerState.BUTTON_TOUCHPAD
		postDelayed(shortButtonPressLiftRunnable, SHORT_BUTTON_PRESS_DURATION_MS)
	}

	private fun triggerStateChanged()
	{
		invalidate()
		stateSubject.onNext(state)
	}
}