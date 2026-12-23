// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL

package com.metallic.chiaki.stream

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import com.google.android.material.color.MaterialColors
import com.metallic.chiaki.common.Preferences
import android.hardware.display.DeviceProductInfo
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.metallic.chiaki.R
import com.metallic.chiaki.databinding.SecondScreenBinding
import com.metallic.chiaki.lib.ControllerState
import io.reactivex.disposables.CompositeDisposable
import io.reactivex.rxkotlin.addTo

/**
 * The second screen of dual-screen handhelds like the AYN Thor, which Android sees as an external
 * display. Emulators for two-screen consoles draw on it the same way, with a [Presentation].
 */
object SecondScreen
{
	// Values of the hidden Display.getType()
	private const val TYPE_WIFI = 3
	private const val TYPE_VIRTUAL = 5

	/** Android's type of the display, null if it doesn't say */
	private fun type(display: Display): Int? = try
	{
		Display::class.java.getMethod("getType").invoke(display) as? Int
	}
	catch(e: Exception)
	{
		null
	}

	/** How the display is attached, from Android 12: built in, or a TV/monitor on a cable. Null if unknown. */
	private fun connection(display: Display): Int? =
		if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
			display.deviceProductInfo?.connectionToSinkType?.takeIf { it != DeviceProductInfo.CONNECTION_TO_SINK_UNKNOWN }
		else
			null

	/**
	 * A TV or monitor plugged in with a cable (USB-C, HDMI). It mirrors the main screen, so it keeps
	 * showing the game instead of the touchpad.
	 */
	private fun isMonitor(display: Display): Boolean
	{
		val connection = connection(display)
		if(connection == DeviceProductInfo.CONNECTION_TO_SINK_DIRECT || connection == DeviceProductInfo.CONNECTION_TO_SINK_TRANSITIVE)
			return true
		if(connection == DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN)
			return false
		val name = display.name.lowercase()
		return "hdmi" in name || "displayport" in name || name.startsWith("dp")
	}

	/**
	 * The built-in second screen, if it's on: a display for presentations other than the one the
	 * stream is on. Wireless and virtual displays mirror the phone and TVs or monitors on a cable
	 * should keep showing the game, so those are left out. A screen that says it's built in comes first.
	 */
	fun find(context: Context, currentDisplayId: Int): Display? =
		context.getSystemService(DisplayManager::class.java)
			?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
			?.filter { it.displayId != currentDisplayId && it.state == Display.STATE_ON && type(it) != TYPE_WIFI && type(it) != TYPE_VIRTUAL && !isMonitor(it) }
			?.minByOrNull { if(connection(it) == DeviceProductInfo.CONNECTION_TO_SINK_BUILT_IN) 0 else 1 }

	/** For the log, in case a device's second screen behaves differently */
	fun describe(display: Display) = "display ${display.displayId} \"${display.name}\", type ${type(display)}, connection ${connection(display)}, flags ${display.flags}"

	/** Every display Android lists, for the log when displays come and go */
	fun describeAll(context: Context) = context.getSystemService(DisplayManager::class.java)?.displays
		?.joinToString("; ") { describe(it) + if(isMonitor(it)) " (TV/monitor)" else "" }
}

/**
 * The DualSense touchpad and the buttons around it on the second screen, while the game plays on
 * the main one. It takes touches but never the focus, so the controller keeps playing on the main
 * screen; any key that reaches it anyway goes to the stream.
 */
class SecondScreenPresentation(
	context: Context,
	display: Display,
	private val ps5: Boolean,
	private val renderer: DualSurfaceRenderer?,
	private val editor: CropEditorController?,
	private val onMirror: (Boolean) -> Unit,
	private val onEditChanged: () -> Unit,
	private val stateCallback: (ControllerState) -> Unit,
	private val menuCallback: () -> Unit,
	private val keyCallback: (KeyEvent) -> Boolean
): Presentation(context, display, R.style.AppTheme)
{
	private val disposable = CompositeDisposable()
	private var touchpadState = ControllerState()
	private var buttons = 0U
	private lateinit var binding: SecondScreenBinding
	private var refreshMirror: () -> Unit = {}
	private var forwarding = true

	fun refresh() {
		refreshMirror()
		binding.paneOverlay.invalidate()
	}

	override fun onCreate(savedInstanceState: Bundle?)
	{
		super.onCreate(savedInstanceState)
		window?.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
		setCancelable(false)
		binding = SecondScreenBinding.inflate(layoutInflater)
		setContentView(binding.root)
		binding.touchpad.controllerState
			.subscribe {
				touchpadState = if (forwarding) it else ControllerState()
				update()
			}
			.addTo(disposable)
		val prefs = Preferences(context)
		val mirror = binding.mirrorButton
		val normalTint = mirror.backgroundTintList
		val normalIcon = mirror.iconTint
		var lastMode: Triple<Boolean, Boolean, Boolean>? = null
		refreshMirror = refresh@{
			val enabled = renderer != null && prefs.mirroring
			val editing = enabled && editor?.editing == true
			val mode = Triple(enabled, editing, prefs.touchpadOverMirror)
			if (lastMode == mode) return@refresh
			lastMode = mode
			forwarding = !enabled || (!editing && prefs.touchpadOverMirror)
			binding.touchpad.cancelInput()
			touchpadState = ControllerState()
			update()
			binding.paneOverlay.visibility = if (editing) View.VISIBLE else View.GONE
			binding.touchpad.visibility = if (forwarding) View.VISIBLE else View.INVISIBLE
			renderer?.setMirroring(enabled)
			binding.idlePad.visibility = if (enabled) View.GONE else View.VISIBLE
			binding.touchpad.setMirrorOverlay(enabled, prefs.touchpadOpacity)
			mirror.isSelected = enabled
			mirror.backgroundTintList = if (enabled)
				ColorStateList.valueOf(MaterialColors.getColor(mirror, androidx.appcompat.R.attr.colorPrimary))
			else normalTint
			mirror.iconTint = if (enabled)
				ColorStateList.valueOf(MaterialColors.getColor(mirror, com.google.android.material.R.attr.colorOnPrimary))
			else normalIcon
		}
		mirror.isEnabled = renderer != null
		if (renderer != null) {
			binding.mirrorSurface.holder.setFormat(PixelFormat.RGBA_8888)
			renderer.watch(binding.mirrorSurface.holder, bottom = true)
			if (editor != null) {
				binding.paneOverlay.bind(editor, null, onEditChanged)
				binding.mirrorSurface.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
					editor.viewport(view.width, view.height)
					onEditChanged()
				}
			}
			mirror.setOnClickListener { onMirror(false) }
			mirror.setOnLongClickListener { onMirror(true); true }
		} else binding.mirrorSurface.visibility = View.GONE
		refresh()
		binding.createButton.contentDescription = context.getString(if(ps5) R.string.second_screen_create else R.string.second_screen_share)
		hold(binding.createButton, ControllerState.BUTTON_SHARE)
		hold(binding.psButton, ControllerState.BUTTON_PS)
		hold(binding.optionsButton, ControllerState.BUTTON_OPTIONS)
		binding.menuButton.setOnClickListener { menuCallback() }
	}

	/** Pressed for as long as the finger is on it, like a controller's button */
	@SuppressLint("ClickableViewAccessibility")
	private fun hold(view: View, button: UInt)
	{
		view.setOnTouchListener { _, event ->
			when(event.actionMasked)
			{
				MotionEvent.ACTION_DOWN -> {
					buttons = buttons or button
					update()
				}
				MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
					buttons = buttons and button.inv()
					update()
				}
			}
			// The button still shows its ripple
			false
		}
	}

	private fun update() = stateCallback(ControllerState(buttons = buttons) or touchpadState)

	override fun dispatchKeyEvent(event: KeyEvent) = keyCallback(event)

	override fun onStop()
	{
		super.onStop()
		binding.touchpad.cancelInput()
		disposable.clear()
		buttons = 0U
		touchpadState = ControllerState()
		update()
	}
}
