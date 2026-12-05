package org.fossify.musicplayer.activities

import android.os.Bundle
import android.widget.SeekBar
import android.widget.Switch
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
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
import org.fossify.musicplayer.helpers.BarLayout
import org.fossify.musicplayer.helpers.BarUnit
import org.fossify.musicplayer.helpers.BarStyle
import org.fossify.musicplayer.helpers.BottomBarStyle
import org.fossify.musicplayer.helpers.NAV_LIBRARY
import org.fossify.musicplayer.helpers.applyBarStyle

class BottomBarSettingsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityBottomBarSettingsBinding::inflate)
    private var pendingIconId: String? = null
    private var layoutHolder: LinearLayout? = null

    /** The buttons picked (by their first id) while a new group is being made. Null when nothing is being picked. */
    private var picked: MutableList<String>? = null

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

        addSection(R.string.bb_group_buttons)
        val buttonsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layoutHolder = buttonsHolder
        holder.addView(buttonsHolder)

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
                picked = null
                buildRows()
                refreshPreview()
            }
        }
        holder.addView(reset)

        updateTextColors(holder)
        renderButtons()
    }

    private fun itemName(id: String): String {
        return getString(
            when (id) {
                BarLayout.AIKU -> R.string.bb_icon_aiku
                BarLayout.SPACE -> R.string.bb_icon_space
                BarIcons.MORE -> R.string.bb_icon_more
                BarIcons.HOME -> R.string.bb_icon_home
                BarIcons.LIBRARY -> R.string.bb_icon_library
                else -> R.string.bb_icon_search
            }
        )
    }

    private fun currentUnits() = BarLayout.parse(config.barLayout)

    private fun saveUnits(units: List<BarUnit>) {
        config.barLayout = BarLayout.serialize(units)
        refreshPreview()
        renderButtons()
    }

    /** Hold a single button to start picking, hold a group to split it. */
    private fun holdUnit(unit: BarUnit) {
        if (picked != null) {
            return
        }

        val first = unit.items.first()
        when {
            first == BarLayout.AIKU -> toast(R.string.bb_aiku_no_group)
            first == BarLayout.SPACE -> toast(R.string.bb_space_no_group)
            unit.items.size > 1 -> {
                val units = currentUnits().toMutableList()
                val at = units.indexOfFirst { it.items.first() == first }
                units.removeAt(at)
                units.addAll(at, unit.items.map { BarUnit(listOf(it)) })
                saveUnits(units)
            }

            else -> {
                picked = mutableListOf(first)
                renderButtons()
            }
        }
    }

    private fun tapUnit(unit: BarUnit) {
        val list = picked ?: return
        val first = unit.items.first()
        when {
            first == BarLayout.AIKU -> toast(R.string.bb_aiku_no_group)
            first == BarLayout.SPACE -> toast(R.string.bb_space_no_group)
            first in list -> {
                list.remove(first)
                if (list.isEmpty()) {
                    picked = null
                }
                renderButtons()
            }

            else -> {
                val total = currentUnits().filter { it.items.first() in list }.sumOf { it.items.size } + unit.items.size
                if (total > BarLayout.MAX_GROUP) {
                    toast(R.string.bb_group_max)
                } else {
                    list.add(first)
                    renderButtons()
                }
            }
        }
    }

    private fun finishGroup() {
        val list = picked ?: return
        if (list.size < 2) {
            toast(R.string.bb_group_select_two)
            return
        }

        val units = currentUnits()
        val chosen = units.filter { it.items.first() in list }
        val at = units.indexOfFirst { it.items.first() in list }
        val rest = units.filter { it !in chosen }.toMutableList()
        rest.add(at, BarUnit(BarLayout.sortGroup(chosen.flatMap { it.items })))
        picked = null
        saveUnits(rest)
    }

    /** Moves a button or group one place to the left (step -1) or to the right (step 1) on the bar. */
    private fun moveUnit(index: Int, step: Int) {
        val units = currentUnits().toMutableList()
        val target = index + step
        if (target !in units.indices) {
            return
        }

        val moved = units[index]
        units[index] = units[target]
        units[target] = moved
        saveUnits(units)
    }

    private fun renderButtons() {
        val holder = layoutHolder ?: return
        holder.removeAllViews()

        val density = resources.displayMetrics.density
        val pad = (16 * density).toInt()
        val textColor = getProperTextColor()
        val primary = getProperPrimaryColor()
        val selecting = picked
        val units = currentUnits()

        units.forEachIndexed { index, unit ->
            val first = unit.items.first()
            val fixed = BarLayout.isFixed(unit)
            val isPicked = selecting != null && first in selecting
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(pad, pad / 4, pad / 2, pad / 4)
                if (isPicked) {
                    setBackgroundColor((primary and 0x00FFFFFF) or 0x33000000)
                }
                setOnLongClickListener {
                    holdUnit(unit)
                    true
                }
                setOnClickListener { tapUnit(unit) }
            }

            val mark = if (selecting == null || fixed) "" else if (isPicked) "\u2611 " else "\u2610 "
            row.addView(TextView(this).apply {
                text = mark + unit.items.joinToString(" + ") { itemName(it) }
                setTextColor(textColor)
                textSize = 16f
                alpha = if (selecting != null && fixed) 0.4f else 1f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })

            listOf(-1 to "\u25C0", 1 to "\u25B6").forEach { (step, symbol) ->
                val enabled = index + step in units.indices
                row.addView(Button(this).apply {
                    text = symbol
                    minWidth = 0
                    minimumWidth = 0
                    setPadding(pad, 0, pad, 0)
                    isEnabled = enabled
                    alpha = if (enabled) 1f else 0.3f
                    setTextColor(textColor)
                    setOnClickListener {
                        picked = null
                        moveUnit(index, step)
                    }
                })
            }
            holder.addView(row)
        }

        if (selecting != null) {
            val actions = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(pad, 0, pad, 0)
            }
            actions.addView(Button(this).apply {
                setText(R.string.bb_group_done)
                setOnClickListener { finishGroup() }
            })
            actions.addView(Button(this).apply {
                setText(R.string.bb_group_cancel)
                setOnClickListener {
                    picked = null
                    renderButtons()
                }
            })
            holder.addView(actions)
        }

        holder.addView(TextView(this).apply {
            setText(R.string.bb_group_hint)
            setTextColor(textColor)
            alpha = 0.6f
            textSize = 13f
            setPadding(pad, pad / 2, pad, pad / 2)
        })
    }
}
