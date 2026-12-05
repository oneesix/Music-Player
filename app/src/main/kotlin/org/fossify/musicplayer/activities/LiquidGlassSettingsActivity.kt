package org.fossify.musicplayer.activities

import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityLiquidGlassSettingsBinding
import org.fossify.musicplayer.databinding.ItemBarSectionBinding
import org.fossify.musicplayer.databinding.ItemBarSettingBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.AikuGlass
import org.fossify.musicplayer.helpers.GlassSetting
import org.fossify.musicplayer.helpers.LiquidGlass

class LiquidGlassSettingsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityLiquidGlassSettingsBinding::inflate)

    /** Opened from Settings - Feature - Aiku, this is Aiku's own copy of the settings, saved separately. */
    private val aiku by lazy { intent.getBooleanExtra(EXTRA_AIKU, false) }
    private val settingList get() = if (aiku) AikuGlass.settings else LiquidGlass.settings

    private fun readValue(key: String, default: Int) =
        if (aiku) config.getAikuGlassValue(key, default) else config.getGlassValue(key, default)

    private fun writeValue(key: String, value: Int) {
        if (aiku) config.setAikuGlassValue(key, value) else config.setGlassValue(key, value)
    }

    private fun resetValues() {
        if (aiku) config.resetAikuGlassValues() else config.resetGlassValues()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        if (aiku) {
            binding.lgSettingsToolbar.title = getString(R.string.ai_glass_title)
        }

        setupEdgeToEdge(padBottomSystem = listOf(binding.lgSettingsScrollview))
        setupMaterialScrollListener(binding.lgSettingsScrollview, binding.lgSettingsAppbar)
        buildRows()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.lgSettingsAppbar, NavigationIcon.Arrow)
    }

    private fun addSection(labelRes: Int) {
        val section = ItemBarSectionBinding.inflate(layoutInflater, binding.lgSettingsHolder, false)
        section.barSectionLabel.setText(labelRes)
        section.barSectionLabel.setTextColor(getProperPrimaryColor())
        binding.lgSettingsHolder.addView(section.root)
    }

    private fun buildRows() {
        val holder = binding.lgSettingsHolder
        holder.removeAllViews()
        val textColor = getProperTextColor()

        if (!LiquidGlass.supported) {
            val note = TextView(this).apply {
                setText(R.string.lg_unsupported)
                setTextColor(textColor)
                val pad = (16 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad, pad, pad / 2)
            }
            holder.addView(note)
        }

        var lastGroup = 0
        settingList.forEach { setting ->
            if (setting.group != lastGroup) {
                lastGroup = setting.group
                addSection(setting.group)
            }

            val current = readValue(setting.key, setting.def)
            when (setting.type) {
                GlassSetting.SWITCH -> holder.addView(buildSwitch(setting, current, textColor))
                GlassSetting.SLIDER -> holder.addView(buildSlider(setting, current))
                GlassSetting.CHOICE -> holder.addView(buildChoice(setting, current))
                else -> holder.addView(buildColor(setting, current))
            }
        }

        val reset = Button(this).apply {
            setText(R.string.bb_reset_default)
            setOnClickListener {
                resetValues()
                buildRows()
            }
        }
        holder.addView(reset)

        updateTextColors(holder)
    }

    private fun buildSwitch(setting: GlassSetting, current: Int, textColor: Int): View {
        return Switch(this).apply {
            setText(setting.label)
            setTextColor(textColor)
            isChecked = current == 1
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
            setOnCheckedChangeListener { _, checked ->
                writeValue(setting.key, if (checked) 1 else 0)
            }
        }
    }

    private fun buildSlider(setting: GlassSetting, current: Int): View {
        val row = ItemBarSettingBinding.inflate(layoutInflater, binding.lgSettingsHolder, false)
        row.barSettingLabel.setText(setting.label)
        row.barSettingValue.text = LiquidGlass.format(this, setting, current)
        row.barSettingSeekbar.max = setting.max - setting.min
        row.barSettingSeekbar.progress = current - setting.min
        row.barSettingSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + setting.min
                writeValue(setting.key, value)
                row.barSettingValue.text = LiquidGlass.format(this@LiquidGlassSettingsActivity, setting, value)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        return row.root
    }

    private fun buildChoice(setting: GlassSetting, current: Int): View {
        val row = ItemBarSettingBinding.inflate(layoutInflater, binding.lgSettingsHolder, false)
        row.barSettingLabel.setText(setting.label)
        row.barSettingValue.text = LiquidGlass.format(this, setting, current)
        row.barSettingSeekbar.visibility = View.GONE
        row.root.setOnClickListener {
            val saved = readValue(setting.key, setting.def)
            val labels = setting.choices.map { getString(it) }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle(setting.label)
                .setSingleChoiceItems(labels, saved) { dialog, which ->
                    writeValue(setting.key, which)
                    row.barSettingValue.text = LiquidGlass.format(this, setting, which)
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
        return row.root
    }

    private fun buildColor(setting: GlassSetting, current: Int): View {
        val row = ItemBarSettingBinding.inflate(layoutInflater, binding.lgSettingsHolder, false)
        row.barSettingLabel.setText(setting.label)
        row.barSettingValue.text = LiquidGlass.format(this, setting, current)
        row.barSettingSeekbar.visibility = View.GONE
        row.root.setOnClickListener {
            val saved = readValue(setting.key, setting.def)
            val input = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_TEXT
                hint = "#RRGGBB"
                if (saved != 0) {
                    setText(String.format("#%06X", saved and 0xFFFFFF))
                }
            }
            val dialog = AlertDialog.Builder(this)
                .setTitle(setting.label)
                .setView(input)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .apply {
                    if (setting.key == LiquidGlass.KEY_TINT_COLOR) {
                        setNeutralButton(R.string.lg_auto) { _, _ ->
                            writeValue(setting.key, 0)
                            row.barSettingValue.text = LiquidGlass.format(this@LiquidGlassSettingsActivity, setting, 0)
                        }
                    }
                }
                .create()
            dialog.setOnShowListener {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val parsed = try {
                        Color.parseColor(input.text.toString().trim())
                    } catch (e: IllegalArgumentException) {
                        null
                    }
                    if (parsed == null) {
                        toast(R.string.lg_color_invalid)
                    } else {
                        val value = parsed or 0xFF000000.toInt()
                        writeValue(setting.key, value)
                        row.barSettingValue.text = LiquidGlass.format(this, setting, value)
                        dialog.dismiss()
                    }
                }
            }
            dialog.show()
        }
        return row.root
    }

    companion object {
        const val EXTRA_AIKU = "aiku"
    }
}
