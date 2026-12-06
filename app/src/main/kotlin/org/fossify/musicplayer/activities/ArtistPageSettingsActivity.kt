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
import org.fossify.musicplayer.databinding.ActivityArtistPageSettingsBinding
import org.fossify.musicplayer.databinding.ItemBarSectionBinding
import org.fossify.musicplayer.databinding.ItemBarSettingBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.ArtistPage
import org.fossify.musicplayer.helpers.GlassSetting

class ArtistPageSettingsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityArtistPageSettingsBinding::inflate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        setupEdgeToEdge(padBottomSystem = listOf(binding.apSettingsScrollview))
        setupMaterialScrollListener(binding.apSettingsScrollview, binding.apSettingsAppbar)
        buildRows()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.apSettingsAppbar, NavigationIcon.Arrow)
    }

    private fun addSection(labelRes: Int) {
        val section = ItemBarSectionBinding.inflate(layoutInflater, binding.apSettingsHolder, false)
        section.barSectionLabel.setText(labelRes)
        section.barSectionLabel.setTextColor(getProperPrimaryColor())
        binding.apSettingsHolder.addView(section.root)
    }

    private fun buildRows() {
        val holder = binding.apSettingsHolder
        holder.removeAllViews()
        val pad = (16 * resources.displayMetrics.density).toInt()

        holder.addView(TextView(this).apply {
            setText(R.string.ap_note)
            setTextColor(getProperTextColor())
            alpha = 0.7f
            setPadding(pad, pad / 2, pad, pad / 2)
        })

        var lastGroup = 0
        ArtistPage.settings.forEach { setting ->
            if (setting.group != lastGroup) {
                lastGroup = setting.group
                addSection(setting.group)
            }
            holder.addView(if (setting.type == GlassSetting.SWITCH) buildSwitch(setting, pad) else buildSlider(setting))
        }

        holder.addView(Button(this).apply {
            setText(R.string.bb_reset_default)
            setOnClickListener {
                config.resetArtistPageValues()
                buildRows()
            }
        })

        updateTextColors(holder)
    }

    private fun buildSwitch(setting: GlassSetting, pad: Int): View {
        return Switch(this).apply {
            setText(setting.label)
            setTextColor(getProperTextColor())
            isChecked = config.getArtistPageValue(setting.key, setting.def) == 1
            setPadding(pad, pad / 2, pad, pad / 2)
            setOnCheckedChangeListener { _, checked ->
                config.setArtistPageValue(setting.key, if (checked) 1 else 0)
            }
        }
    }

    private fun buildSlider(setting: GlassSetting): View {
        val row = ItemBarSettingBinding.inflate(layoutInflater, binding.apSettingsHolder, false)
        row.barSettingLabel.setText(setting.label)
        val current = config.getArtistPageValue(setting.key, setting.def).coerceIn(setting.min, setting.max)
        row.barSettingValue.text = "$current${setting.unit}"
        row.barSettingSeekbar.max = setting.max - setting.min
        row.barSettingSeekbar.progress = current - setting.min
        row.barSettingSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + setting.min
                config.setArtistPageValue(setting.key, value)
                row.barSettingValue.text = "$value${setting.unit}"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        return row.root
    }
}
