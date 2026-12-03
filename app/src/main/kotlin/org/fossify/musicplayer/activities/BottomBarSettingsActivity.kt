package org.fossify.musicplayer.activities

import android.os.Bundle
import android.widget.SeekBar
import android.widget.Switch
import android.widget.Button
import androidx.activity.result.contract.ActivityResultContracts
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityBottomBarSettingsBinding
import org.fossify.musicplayer.databinding.ItemBarIconBinding
import org.fossify.musicplayer.databinding.ItemBarSectionBinding
import org.fossify.musicplayer.databinding.ItemBarSettingBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.BarIcons
import org.fossify.musicplayer.helpers.BarStyle
import org.fossify.musicplayer.helpers.BottomBarStyle
import org.fossify.musicplayer.helpers.NAV_LIBRARY
import org.fossify.musicplayer.helpers.applyBarStyle

class BottomBarSettingsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityBottomBarSettingsBinding::inflate)
    private var pendingIconId: String? = null

    private val pickIcon = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val id = pendingIconId
        if (uri != null && id != null) {
            when (BarIcons.save(this, id, uri)) {
                BarIcons.SaveResult.OK -> {
                    buildRows()
                    refreshPreview()
                }

                BarIcons.SaveResult.NOT_SQUARE -> toast(R.string.bb_icon_not_square)
                BarIcons.SaveResult.FAILED -> toast(R.string.bb_icon_failed)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        setupEdgeToEdge(padBottomSystem = listOf(binding.barSettingsScrollview))
        setupMaterialScrollListener(binding.barSettingsScrollview, binding.barSettingsAppbar)
        buildRows()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.barSettingsAppbar, NavigationIcon.Arrow)
        refreshPreview()
    }

    private fun refreshPreview() {
        binding.previewBars.applyBarStyle(BarStyle.from(this), NAV_LIBRARY)
        binding.previewBars.currentTrackBar.root.showPreview(getString(R.string.bb_sample_title), getString(R.string.bb_sample_artist))
    }

    private fun addSection(labelRes: Int) {
        val section = ItemBarSectionBinding.inflate(layoutInflater, binding.barSettingsHolder, false)
        section.barSectionLabel.setText(labelRes)
        section.barSectionLabel.setTextColor(getProperPrimaryColor())
        binding.barSettingsHolder.addView(section.root)
    }

    private fun buildRows() {
        val holder = binding.barSettingsHolder
        holder.removeAllViews()

        var lastGroup = 0
        BottomBarStyle.settings.forEach { setting ->
            if (setting.group != lastGroup) {
                lastGroup = setting.group
                addSection(setting.group)
            }

            val row = ItemBarSettingBinding.inflate(layoutInflater, holder, false)
            row.barSettingLabel.setText(setting.label)

            val current = config.getBarValue(setting.key, setting.def)
            row.barSettingValue.text = BottomBarStyle.format(setting, current)
            row.barSettingSeekbar.max = setting.max - setting.min
            row.barSettingSeekbar.progress = current - setting.min
            row.barSettingSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = progress + setting.min
                    config.setBarValue(setting.key, value)
                    row.barSettingValue.text = BottomBarStyle.format(setting, value)
                    refreshPreview()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })

            holder.addView(row.root)
        }

        addSection(R.string.bb_custom_icons)
        val textColor = getProperTextColor()
        val tintSwitch = Switch(this).apply {
            setText(R.string.bb_tint_icons)
            setTextColor(textColor)
            isChecked = config.tintCustomIcons
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
            setOnCheckedChangeListener { _, checked ->
                config.tintCustomIcons = checked
                buildRows()
                refreshPreview()
            }
        }
        holder.addView(tintSwitch)
        BarIcons.all.forEach { icon ->
            val row = ItemBarIconBinding.inflate(layoutInflater, holder, false)
            row.barIconLabel.setText(icon.label)
            row.barIconPreview.setImageDrawable(BarIcons.icon(this, icon.id, textColor))
            row.barIconHolder.setOnClickListener {
                pendingIconId = icon.id
                pickIcon.launch("image/png")
            }
            row.barIconReset.setOnClickListener {
                BarIcons.reset(this, icon.id)
                buildRows()
                refreshPreview()
            }
            holder.addView(row.root)
        }

        val reset = Button(this).apply {
            setText(R.string.bb_reset_default)
            setOnClickListener {
                config.resetBarValues()
                buildRows()
                refreshPreview()
            }
        }
        holder.addView(reset)

        updateTextColors(holder)
    }
}
