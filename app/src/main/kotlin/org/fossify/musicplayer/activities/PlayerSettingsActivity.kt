package org.fossify.musicplayer.activities

import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityPlayerSettingsBinding
import org.fossify.musicplayer.databinding.ItemBarIconBinding
import org.fossify.musicplayer.databinding.ItemBarSectionBinding
import org.fossify.musicplayer.databinding.ItemBarSettingBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.BarIcons
import org.fossify.musicplayer.helpers.PlayerIcons
import org.fossify.musicplayer.helpers.PlayerStyle

class PlayerSettingsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityPlayerSettingsBinding::inflate)
    private var pendingIconId: String? = null
    private val rowViews = HashMap<String, View>()
    private val isLyricsWindow get() = intent.getBooleanExtra("lyrics_window", false)
    private val isLyricsAnim get() = intent.getBooleanExtra("lyrics_anim", false)

    private val pickIcon = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val id = pendingIconId
        if (uri != null && id != null) {
            when (PlayerIcons.save(this, id, uri)) {
                BarIcons.SaveResult.OK -> buildRows()
                BarIcons.SaveResult.NOT_SQUARE -> toast(R.string.bb_icon_not_square)
                BarIcons.SaveResult.FAILED -> toast(R.string.bb_icon_failed)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        setupEdgeToEdge(padBottomSystem = listOf(binding.playerSettingsScrollview))
        setupMaterialScrollListener(binding.playerSettingsScrollview, binding.playerSettingsAppbar)
        if (isLyricsWindow) {
            binding.playerSettingsToolbar.title = getString(R.string.lyw_window)
        } else if (isLyricsAnim) {
            binding.playerSettingsToolbar.title = getString(R.string.lya_title)
        }
        buildRows()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.playerSettingsAppbar, NavigationIcon.Arrow)
    }

    private fun addSection(labelRes: Int) {
        val section = ItemBarSectionBinding.inflate(layoutInflater, binding.playerSettingsHolder, false)
        section.barSectionLabel.setText(labelRes)
        section.barSectionLabel.setTextColor(getProperPrimaryColor())
        binding.playerSettingsHolder.addView(section.root)
    }

    private fun buildRows() {
        val holder = binding.playerSettingsHolder
        holder.removeAllViews()
        rowViews.clear()

        var lastGroup = 0
        val settings = when {
            isLyricsWindow -> org.fossify.musicplayer.helpers.LyricsWindowStyle.settings
            isLyricsAnim -> org.fossify.musicplayer.helpers.LyricsAnimStyle.settings
            else -> PlayerStyle.settings
        }
        settings.forEach { setting ->
            if (setting.group != lastGroup) {
                lastGroup = setting.group
                addSection(setting.group)
            }

            val row = ItemBarSettingBinding.inflate(layoutInflater, holder, false)
            row.barSettingLabel.setText(setting.label)

            val current = config.getPlayerValue(setting.key, setting.def)
            row.barSettingValue.text = PlayerStyle.format(this, setting, current)
            row.barSettingSeekbar.max = setting.max - setting.min
            row.barSettingSeekbar.progress = current - setting.min
            row.barSettingSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val value = progress + setting.min
                    config.setPlayerValue(setting.key, value)
                    row.barSettingValue.text = PlayerStyle.format(this@PlayerSettingsActivity, setting, value)
                    updateLyricsRows()
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}

                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })

            holder.addView(row.root)
            rowViews[setting.key] = row.root
        }
        updateLyricsRows()

        if (!isLyricsWindow && !isLyricsAnim) addCustomIconRows()

        val reset = Button(this).apply {
            setText(R.string.pl_reset_default)
            setOnClickListener {
                if (isLyricsWindow || isLyricsAnim) {
                    settings.forEach { config.setPlayerValue(it.key, it.def) }
                } else {
                    config.resetPlayerValues()
                }
                buildRows()
            }
        }
        holder.addView(reset)

        updateTextColors(holder)
    }

    /** In the lyrics window, haze on leaves only the position and the blur radius. The fade rows are hidden, not deleted. */
    private fun updateLyricsRows() {
        if (!isLyricsWindow) return
        listOf("top", "bottom").forEach { bar ->
            val haze = config.getPlayerValue("lyw_${bar}_haze", 0) == 1
            rowViews["lyw_${bar}_blur"]?.visibility = if (haze) View.VISIBLE else View.GONE
            rowViews["lyw_${bar}_strength"]?.visibility = if (haze) View.GONE else View.VISIBLE
            rowViews["lyw_${bar}_fade"]?.visibility = if (haze) View.GONE else View.VISIBLE
        }
    }

    private fun addCustomIconRows() {
        addSection(R.string.pl_group_custom_icons)
        val holder = binding.playerSettingsHolder
        val textColor = getProperTextColor()
        val pad = (16 * resources.displayMetrics.density).toInt()

        val tintSwitch = Switch(this).apply {
            setText(R.string.pl_tint_icons)
            setTextColor(textColor)
            isChecked = config.playerTintIcons
            setPadding(pad, pad / 2, pad, pad / 2)
            setOnCheckedChangeListener { _, checked ->
                config.playerTintIcons = checked
                buildRows()
            }
        }
        holder.addView(tintSwitch)

        PlayerIcons.all.forEach { icon ->
            val row = ItemBarIconBinding.inflate(layoutInflater, holder, false)
            row.barIconLabel.setText(icon.label)
            row.barIconPreview.setImageResource(icon.defaultRes)
            PlayerIcons.show(row.barIconPreview, icon.id, textColor)
            row.barIconHolder.setOnClickListener {
                pendingIconId = icon.id
                pickIcon.launch("image/png")
            }
            row.barIconReset.setOnClickListener {
                PlayerIcons.reset(this, icon.id)
                buildRows()
            }
            holder.addView(row.root)
        }
    }

    // The old three-icon order is not used by the bottom pills any more. The saved value is kept.
    @Suppress("unused")
    private fun addOrderRows() {
        addSection(R.string.pl_group_order)
        val holder = binding.playerSettingsHolder
        val order = PlayerStyle.order(this).toMutableList()
        val pad = (16 * resources.displayMetrics.density).toInt()
        val labels = mapOf(
            PlayerStyle.ICON_SHUFFLE to R.string.pl_icon_shuffle,
            PlayerStyle.ICON_QUEUE to R.string.pl_icon_queue,
            PlayerStyle.ICON_REPEAT to R.string.pl_icon_repeat
        )

        order.forEachIndexed { index, iconId ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(pad, pad / 4, pad, pad / 4)
            }

            val label = TextView(this).apply {
                text = "${index + 1}. ${getString(labels.getValue(iconId))}"
                setTextColor(getProperTextColor())
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(label)

            val up = Button(this).apply {
                text = "\u25B2"
                contentDescription = getString(R.string.pl_move_up)
                isEnabled = index > 0
                setOnClickListener { moveIcon(order, index, index - 1) }
            }
            val down = Button(this).apply {
                text = "\u25BC"
                contentDescription = getString(R.string.pl_move_down)
                isEnabled = index < order.size - 1
                setOnClickListener { moveIcon(order, index, index + 1) }
            }
            row.addView(up)
            row.addView(down)
            holder.addView(row)
        }
    }

    @Suppress("unused")
    private fun moveIcon(order: MutableList<Int>, from: Int, to: Int) {
        val item = order.removeAt(from)
        order.add(to, item)
        config.playerIconOrder = order.joinToString(",")
        buildRows()
    }
}
