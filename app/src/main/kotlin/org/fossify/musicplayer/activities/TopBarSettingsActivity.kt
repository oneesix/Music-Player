package org.fossify.musicplayer.activities

import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.SeekBar
import android.widget.Switch
import androidx.activity.result.contract.ActivityResultContracts
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityTopBarSettingsBinding
import org.fossify.musicplayer.databinding.ItemBarIconBinding
import org.fossify.musicplayer.databinding.ItemBarSectionBinding
import org.fossify.musicplayer.databinding.ItemBarSettingBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.BarIcons
import org.fossify.musicplayer.helpers.TopBarStyle
import org.fossify.musicplayer.helpers.TopStyle
import org.fossify.musicplayer.helpers.applyTopStyle
import org.fossify.musicplayer.helpers.setTopBarTexts

class TopBarSettingsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityTopBarSettingsBinding::inflate)

    private val pickIcon = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            when (BarIcons.save(this, TopBarStyle.CUSTOM_SORT_ICON_ID, uri)) {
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

        setupEdgeToEdge(padBottomSystem = listOf(binding.topSettingsScrollview))
        setupMaterialScrollListener(binding.topSettingsScrollview, binding.topSettingsAppbar)
        buildRows()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.topSettingsAppbar, NavigationIcon.Arrow)
        refreshPreview()
    }

    private fun refreshPreview() {
        val style = TopStyle.from(this)
        binding.previewTopBar.applyTopStyle(style)
        binding.previewTopBar.setTopBarTexts(getString(R.string.albums), 24, true)
        binding.topPreviewHolder.setBackgroundColor(style.stripColor(this))
        (binding.previewTopBar.root.layoutParams as ViewGroup.MarginLayoutParams).let {
            it.marginStart = style.margin
            it.marginEnd = style.margin
            binding.previewTopBar.root.layoutParams = it
        }
    }

    private fun addSection(labelRes: Int) {
        val section = ItemBarSectionBinding.inflate(layoutInflater, binding.topSettingsHolder, false)
        section.barSectionLabel.setText(labelRes)
        section.barSectionLabel.setTextColor(getProperPrimaryColor())
        binding.topSettingsHolder.addView(section.root)
    }

    private fun buildRows() {
        val holder = binding.topSettingsHolder
        holder.removeAllViews()
        val textColor = getProperTextColor()

        var lastGroup = 0
        TopBarStyle.settings.forEach { setting ->
            if (setting.group != lastGroup) {
                lastGroup = setting.group
                addSection(setting.group)
            }

            val current = config.getTopValue(setting.key, setting.def)
            if (setting.isSwitch) {
                val switch = Switch(this).apply {
                    setText(setting.label)
                    setTextColor(textColor)
                    isChecked = current == 1
                    val pad = (16 * resources.displayMetrics.density).toInt()
                    setPadding(pad, pad / 2, pad, pad / 2)
                    setOnCheckedChangeListener { _, checked ->
                        config.setTopValue(setting.key, if (checked) 1 else 0)
                        refreshPreview()
                    }
                }
                holder.addView(switch)
                return@forEach
            }

            val row = ItemBarSettingBinding.inflate(layoutInflater, holder, false)
            row.barSettingLabel.setText(setting.label)
            row.barSettingValue.text = TopBarStyle.format(this, setting, current)
            row.barSettingSeekbar.max = setting.max - setting.min
            row.barSettingSeekbar.progress = current - setting.min
            row.barSettingSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = progress + setting.min
                    config.setTopValue(setting.key, value)
                    row.barSettingValue.text = TopBarStyle.format(this@TopBarSettingsActivity, setting, value)
                    refreshPreview()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })

            holder.addView(row.root)
        }

        addSection(R.string.tb_sort_icon)
        val customExists = BarIcons.load(this, TopBarStyle.CUSTOM_SORT_ICON_ID, textColor) != null
        TopBarStyle.sortIconRes.forEachIndexed { index, res ->
            val row = ItemBarIconBinding.inflate(layoutInflater, holder, false)
            val selected = !customExists && config.topSortIcon == index
            val label = getString(TopBarStyle.sortIconLabels[index])
            row.barIconLabel.text = if (selected) "\u2713 $label" else label
            row.barIconPreview.setImageDrawable(resources.getDrawable(res, theme).mutate().apply { setTint(textColor) })
            row.barIconReset.visibility = android.view.View.GONE
            row.barIconHolder.setOnClickListener {
                config.topSortIcon = index
                BarIcons.reset(this, TopBarStyle.CUSTOM_SORT_ICON_ID)
                buildRows()
                refreshPreview()
            }
            holder.addView(row.root)
        }

        val custom = ItemBarIconBinding.inflate(layoutInflater, holder, false)
        custom.barIconLabel.text = if (customExists) "\u2713 ${getString(R.string.tb_custom_icon)}" else getString(R.string.tb_custom_icon)
        custom.barIconPreview.setImageDrawable(TopBarStyle.sortIcon(this, textColor))
        custom.barIconHolder.setOnClickListener {
            pickIcon.launch("image/png")
        }
        custom.barIconReset.setOnClickListener {
            BarIcons.reset(this, TopBarStyle.CUSTOM_SORT_ICON_ID)
            buildRows()
            refreshPreview()
        }
        holder.addView(custom.root)

        val reset = Button(this).apply {
            setText(R.string.bb_reset_default)
            setOnClickListener {
                config.resetTopValues()
                BarIcons.reset(this@TopBarSettingsActivity, TopBarStyle.CUSTOM_SORT_ICON_ID)
                buildRows()
                refreshPreview()
            }
        }
        holder.addView(reset)

        updateTextColors(holder)
    }
}
