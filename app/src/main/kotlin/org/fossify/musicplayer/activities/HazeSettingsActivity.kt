package org.fossify.musicplayer.activities

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityHazeSettingsBinding
import org.fossify.musicplayer.databinding.ItemBarSectionBinding
import org.fossify.musicplayer.databinding.ItemBarSettingBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.BarStyle
import org.fossify.musicplayer.helpers.GlassSetting
import org.fossify.musicplayer.helpers.HazeBlur
import org.fossify.musicplayer.helpers.HazeBottomStyle
import org.fossify.musicplayer.helpers.NAV_LIBRARY
import org.fossify.musicplayer.helpers.applyBarStyle
import org.fossify.musicplayer.views.HazeModel
import org.fossify.musicplayer.views.HazePreviewContent

class HazeSettingsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityHazeSettingsBinding::inflate)
    private val previewModel = HazeModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        setupEdgeToEdge(padBottomSystem = listOf(binding.hzSettingsScrollview))
        setupMaterialScrollListener(binding.hzSettingsScrollview, binding.hzSettingsAppbar)
        binding.hzPreviewCompose.setContent { HazePreviewContent(previewModel) }
        buildRows()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.hzSettingsAppbar, NavigationIcon.Arrow)
        refreshPreview()
    }

    /** The demo is the bottom bar over a scrolling fake home screen, with the haze blur behind the bar. */
    private fun refreshPreview() {
        val bars = binding.hzPreviewBars
        bars.applyBarStyle(BarStyle.from(this), NAV_LIBRARY)
        bars.currentTrackBar.root.showPreview(getString(R.string.bb_sample_title), getString(R.string.bb_sample_artist))
        val style = HazeBottomStyle.from(this)
        previewModel.style = style
        val topStyle = HazeBottomStyle.fromTop(this)
        previewModel.topStyle = topStyle
        val topExtra = topStyle.heightOffsetDp * resources.displayMetrics.density
        previewModel.topHeightPx = (80 * resources.displayMetrics.density + topExtra).coerceAtLeast(0f)
        bars.root.post {
            val extra = style.heightOffsetDp * resources.displayMetrics.density
            previewModel.heightPx = (bars.root.height + extra).coerceAtLeast(0f)
        }
    }

    private fun addSection(labelRes: Int) {
        val section = ItemBarSectionBinding.inflate(layoutInflater, binding.hzSettingsHolder, false)
        section.barSectionLabel.setText(labelRes)
        section.barSectionLabel.setTextColor(getProperPrimaryColor())
        binding.hzSettingsHolder.addView(section.root)
    }

    private fun buildRows() {
        val holder = binding.hzSettingsHolder
        holder.removeAllViews()
        val textColor = getProperTextColor()
        val pad = (16 * resources.displayMetrics.density).toInt()

        val note = TextView(this).apply {
            setText(R.string.hz_note)
            setTextColor(textColor)
            alpha = 0.7f
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        holder.addView(note)

        var lastGroup = 0
        HazeBlur.settings.forEach { setting ->
            if (setting.group != lastGroup) {
                lastGroup = setting.group
                addSection(setting.group)
            }
            holder.addView(
                if (setting.type == GlassSetting.SWITCH) buildSwitch(setting, pad, false) else buildSlider(setting, false)
            )
        }
        HazeBlur.topSettings.forEach { setting ->
            if (setting.group != lastGroup) {
                lastGroup = setting.group
                addSection(setting.group)
            }
            holder.addView(
                if (setting.type == GlassSetting.SWITCH) buildSwitch(setting, pad, true) else buildSlider(setting, true)
            )
        }

        val reset = Button(this).apply {
            setText(R.string.bb_reset_default)
            setOnClickListener {
                config.resetHazeValues()
                buildRows()
                refreshPreview()
            }
        }
        holder.addView(reset)

        updateTextColors(holder)
    }

    private fun buildSwitch(setting: GlassSetting, pad: Int, top: Boolean): View {
        return Switch(this).apply {
            setText(setting.label)
            setTextColor(getProperTextColor())
            isChecked = (if (top) config.getHazeTopValue(setting.key, setting.def) else config.getHazeValue(setting.key, setting.def)) == 1
            setPadding(pad, pad / 2, pad, pad / 2)
            setOnCheckedChangeListener { _, checked ->
                if (top) config.setHazeTopValue(setting.key, if (checked) 1 else 0) else config.setHazeValue(setting.key, if (checked) 1 else 0)
                refreshPreview()
            }
        }
    }

    private fun buildSlider(setting: GlassSetting, top: Boolean): View {
        val row = ItemBarSettingBinding.inflate(layoutInflater, binding.hzSettingsHolder, false)
        row.barSettingLabel.setText(setting.label)
        val current = if (top) config.getHazeTopValue(setting.key, setting.def) else config.getHazeValue(setting.key, setting.def)
        row.barSettingValue.text = "$current${setting.unit}"
        row.barSettingSeekbar.max = setting.max - setting.min
        row.barSettingSeekbar.progress = current - setting.min
        row.barSettingSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + setting.min
                if (top) config.setHazeTopValue(setting.key, value) else config.setHazeValue(setting.key, value)
                row.barSettingValue.text = "$value${setting.unit}"
                refreshPreview()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        return row.root
    }
}
