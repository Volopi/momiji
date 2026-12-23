// SPDX-License-Identifier: LicenseRef-AGPL-3.0-only-OpenSSL
package com.metallic.chiaki.stream

import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.metallic.chiaki.R
import com.metallic.chiaki.databinding.ViewCropEditorBinding

/** Owns only the activity's views and dialogs. The draft and presets live in StreamViewModel. */
class CropEditorUi(
    private val ui: ViewCropEditorBinding, video: View, private val model: StreamViewModel,
    private val changed: () -> Unit, finish: (Boolean) -> Unit
) {
    private val context = ui.root.context
    private val editor = model.editor
    private val store = model.presets
    private val layouts = listOf(ui.single, ui.split, ui.asymmetric, ui.quad, ui.pip)
    private val shapes = listOf(ui.rectangle, ui.circle, ui.freeform)
    private var dialog: AlertDialog? = null
    private var controls: Triple<CropLayout, CropShape, Boolean>? = null

    init {
        ui.frames.bind(editor, video, changed)
        layouts.forEachIndexed { i, button ->
            button.setOnClickListener { editor.layout(CropLayout.values()[i]); changed() }
        }
        shapes.forEachIndexed { i, button ->
            button.setOnClickListener { editor.shape(CropShape.values()[i]); changed() }
        }
        ui.preset.setOnClickListener { choosePreset() }
        ui.reset.setOnClickListener { editor.reset(); changed() }
        ui.done.isSelected = true
        ui.done.setOnClickListener { finish(true) }
        ui.off.setOnClickListener { finish(false) }
        ui.moveDock.setOnClickListener {
            // Uncover the bottom corners for minimaps.
            for (view in listOf(ui.dock, ui.instructions)) {
                val params = view.layoutParams as FrameLayout.LayoutParams
                params.gravity = Gravity.CENTER_HORIZONTAL or
                    (if ((params.gravity and Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP) Gravity.BOTTOM else Gravity.TOP)
                view.layoutParams = params
            }
        }
    }

    fun refresh() {
        ui.frames.invalidate()
        val config = editor.config
        val fixed = config.layout == CropLayout.PIP_CIRCLE && editor.active == 1
        val current = Triple(config.layout, config.shape(editor.active), fixed)
        if (controls == current) return
        controls = current
        ui.preset.text = context.getString(R.string.crop_selector, store.active.name)
        ui.instructions.text = context.getString(R.string.crop_header) +
            if (config.layout.count > 1) "\n" + context.getString(R.string.crop_multi) else ""
        layouts.forEachIndexed { i, view -> view.isSelected = i == config.layout.ordinal }
        shapes.forEachIndexed { i, view ->
            view.isSelected = i == current.second.ordinal
            view.isEnabled = !fixed || view.isSelected
            view.alpha = if (view.isEnabled) 1f else .4f
        }
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    private fun commitSelection() {
        model.persistPresets()
        editor.load(store.active.config)
        controls = null
        changed()
    }

    private fun choosePreset() {
        val presets = store.presets
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        presets.forEach { preset ->
            actions.add((if (preset.id == store.activeId) "✓ " else "") + preset.name to {
                store.select(preset.id)
                commitSelection()
            })
        }
        actions.add(context.getString(R.string.crop_new) to { namePreset(true) })
        if (store.activeId != CropPresetStore.DEFAULT) {
            actions.add(context.getString(R.string.crop_rename) to { namePreset(false) })
            actions.add(context.getString(R.string.action_delete) to {
                dialog = MaterialAlertDialogBuilder(context)
                    .setMessage(context.getString(R.string.crop_delete, store.active.name))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.action_delete) { _, _ -> store.delete(); commitSelection() }
                    .show()
            })
        }
        dialog = MaterialAlertDialogBuilder(context)
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }.show()
    }

    private fun namePreset(create: Boolean) {
        val input = EditText(context).apply {
            hint = context.getString(R.string.crop_name)
            setSingleLine()
            if (!create) setText(store.active.name)
            selectAll()
        }
        val prompt = MaterialAlertDialogBuilder(context)
            .setTitle(if (create) R.string.crop_new else R.string.crop_rename)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.action_save, null).show()
        dialog = prompt
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (store.named(input.text.toString(), editor.config, create)) {
                commitSelection()
                prompt.dismiss()
            } else input.error = context.getString(R.string.crop_invalid)
        }
    }
}
