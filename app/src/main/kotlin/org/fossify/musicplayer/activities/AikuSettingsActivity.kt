package org.fossify.musicplayer.activities

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import org.fossify.commons.dialogs.ColorPickerDialog
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.models.RadioItem
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityAikuSettingsBinding
import org.fossify.musicplayer.databinding.ItemBarSectionBinding
import org.fossify.musicplayer.databinding.ItemBarSettingBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.AikuChoice
import org.fossify.musicplayer.helpers.AikuLog
import org.fossify.musicplayer.helpers.AikuSlider
import org.fossify.musicplayer.helpers.AikuStyle
import kotlin.math.roundToInt

/** Settings - Feature - Aiku. The buddy at the top is a live preview: tap it, or move your finger around it. */
class AikuSettingsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityAikuSettingsBinding::inflate)

    /** Opened for the player, this is the player's own copy of every setting, saved separately. */
    private val player by lazy { intent.getBooleanExtra(EXTRA_PLAYER, false) }

    private fun getValue(key: String, default: Int) = config.getAikuValue(AikuStyle.key(key, player), default)

    private fun putValue(key: String, value: Int) = config.setAikuValue(AikuStyle.key(key, player), value)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        if (player) {
            binding.aikuSettingsToolbar.title = getString(R.string.ai_player_title)
        }

        setupEdgeToEdge(padBottomSystem = listOf(binding.aikuSettingsScrollview))
        setupMaterialScrollListener(binding.aikuSettingsScrollview, binding.aikuSettingsAppbar)
        buildRows()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.aikuSettingsAppbar, NavigationIcon.Arrow)
        refreshPreview(false)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val screen = resources.displayMetrics
                binding.aikuPreview.lookAt(ev.rawX, ev.rawY, screen.widthPixels.toFloat(), screen.heightPixels.toFloat())
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> binding.aikuPreview.lookRest()
        }

        return super.dispatchTouchEvent(ev)
    }

    private fun refreshPreview(talk: Boolean) {
        val density = resources.displayMetrics.density
        val titleColor = if (player && config.colorfulXEnabled) {
            getValue(AikuStyle.KEY_CX_TITLE, getProperTextColor())
        } else {
            null
        }
        binding.aikuPreview.applyAiku((52 * density).roundToInt(), 0, player, titleColor)
        binding.aikuPreviewHolder.post {
            if (talk) {
                binding.aikuPreview.poke()
            }
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun addSection(labelRes: Int) {
        val section = ItemBarSectionBinding.inflate(layoutInflater, binding.aikuSettingsHolder, false)
        section.barSectionLabel.setText(labelRes)
        section.barSectionLabel.setTextColor(getProperPrimaryColor())
        binding.aikuSettingsHolder.addView(section.root)
    }

    private fun addSlider(setting: AikuSlider) {
        val holder = binding.aikuSettingsHolder
        val current = getValue(setting.key, setting.def)
        val row = ItemBarSettingBinding.inflate(layoutInflater, holder, false)
        row.barSettingLabel.setText(setting.label)
        row.barSettingValue.text = AikuStyle.format(this, setting, current)
        row.barSettingSeekbar.max = setting.max - setting.min
        row.barSettingSeekbar.progress = current - setting.min
        row.barSettingSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + setting.min
                putValue(setting.key, value)
                row.barSettingValue.text = AikuStyle.format(this@AikuSettingsActivity, setting, value)
                refreshPreview(false)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (setting.group == R.string.ai_group_bubble) {
                    refreshPreview(true)
                }
            }
        })
        holder.addView(row.root)
    }

    private fun addTextRow(text: String, onClick: () -> Unit): TextView {
        val row = TextView(this).apply {
            this.text = text
            setTextColor(getProperTextColor())
            textSize = 16f
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { onClick() }
        }
        binding.aikuSettingsHolder.addView(row)
        return row
    }

    /** A setting that ColorfulX handles by itself in the player. It stays saved, it only cannot be changed here. */
    private fun addDisabledRow(labelRes: Int, noteRes: Int) {
        val row = addTextRow("${getString(labelRes)}: ${getString(noteRes)}") {}
        row.alpha = 0.5f
    }

    private fun addChoice(choice: AikuChoice) {
        val current = getValue(choice.key, choice.def).coerceIn(0, choice.options.lastIndex)
        addTextRow("${getString(choice.label)}: ${getString(choice.options[current])}") {
            val items = ArrayList(choice.options.mapIndexed { index, res -> RadioItem(index, getString(res)) })
            RadioGroupDialog(this, items, current) {
                putValue(choice.key, it as Int)
                buildRows()
                refreshPreview(choice.key == AikuStyle.KEY_BUBBLE_POS || choice.key == AikuStyle.KEY_BUBBLE_STYLE)
            }
        }
    }

    private fun addColor(key: String, labelRes: Int) {
        val current = getValue(key, AikuStyle.defaultColor(key))
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener {
                ColorPickerDialog(this@AikuSettingsActivity, current) { wasPositivePressed, color ->
                    if (wasPositivePressed) {
                        putValue(key, color or 0xFF000000.toInt())
                        buildRows()
                        refreshPreview(true)
                    }
                }
            }
        }

        val label = TextView(this).apply {
            setText(labelRes)
            setTextColor(getProperTextColor())
            textSize = 16f
        }
        row.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(current)
                setStroke(dp(1), getProperTextColor())
            }
        }
        row.addView(dot, LinearLayout.LayoutParams(dp(28), dp(28)))
        binding.aikuSettingsHolder.addView(row)
    }

    private fun addPresets() {
        addTextRow(getString(R.string.ai_presets)) {
            val items = ArrayList(AikuStyle.presets.mapIndexed { index, preset -> RadioItem(index, getString(preset.label)) })
            RadioGroupDialog(this, items, -1) {
                val preset = AikuStyle.presets[it as Int]
                putValue(AikuStyle.KEY_CENTER_COLOR, preset.center)
                putValue(AikuStyle.KEY_EDGE_COLOR, preset.edge)
                putValue(AikuStyle.KEY_EYE_COLOR, AikuStyle.DEF_EYE_COLOR)
                buildRows()
                refreshPreview(true)
            }
        }
    }

    /** The last crash or Aiku error, kept as text so it can be copied and sent for a fix. */
    private fun showCrashReport() {
        val report = AikuLog.read(this)
        val builder = AlertDialog.Builder(this)
            .setTitle(R.string.ai_crash_report)
            .setMessage(report ?: getString(R.string.ai_crash_none))
            .setNegativeButton(R.string.ai_close, null)
        if (report != null) {
            builder.setPositiveButton(R.string.ai_copy) { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Aiku crash report", report))
            }
            builder.setNeutralButton(R.string.ai_clear) { _, _ -> AikuLog.clear(this) }
        }
        builder.show()
    }

    private fun buildRows() {
        val holder = binding.aikuSettingsHolder
        holder.removeAllViews()

        val switch = Switch(this).apply {
            setText(if (player) R.string.ai_player_show else R.string.ai_show)
            setTextColor(getProperTextColor())
            isChecked = getValue(AikuStyle.KEY_ENABLED, if (player) 0 else 1) == 1
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnCheckedChangeListener { _, checked ->
                putValue(AikuStyle.KEY_ENABLED, if (checked) 1 else 0)
                refreshPreview(false)
            }
        }
        holder.addView(switch)

        addSection(R.string.ai_group_motion)
        AikuStyle.sliders.filter { it.group == R.string.ai_group_motion && it.key != AikuStyle.KEY_IDLE_EVERY }.forEach { addSlider(it) }
        val idleSwitch = Switch(this).apply {
            setText(R.string.ai_idle)
            setTextColor(getProperTextColor())
            isChecked = getValue(AikuStyle.KEY_IDLE, 0) == 1
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setOnCheckedChangeListener { _, checked ->
                putValue(AikuStyle.KEY_IDLE, if (checked) 1 else 0)
                refreshPreview(false)
            }
        }
        holder.addView(idleSwitch)
        addSlider(AikuStyle.slider(AikuStyle.KEY_IDLE_EVERY))

        addSection(R.string.ai_group_body)
        addChoice(AikuStyle.choice(AikuStyle.KEY_SHAPE))
        if (player && config.colorfulXEnabled) {
            // ColorfulX in the player: the title text color is the base color.
            addDisabledRow(R.string.ai_center_color, R.string.ai_cx_center_note)
            addSlider(AikuStyle.slider(AikuStyle.KEY_CENTER_SHADE))
            addDisabledRow(R.string.ai_edge_color, R.string.ai_cx_edge_note)
        } else {
            addPresets()
            addColor(AikuStyle.KEY_CENTER_COLOR, R.string.ai_center_color)
            addColor(AikuStyle.KEY_EDGE_COLOR, R.string.ai_edge_color)
        }
        addSlider(AikuStyle.slider(AikuStyle.KEY_CENTER_SIZE))
        addSlider(AikuStyle.slider(AikuStyle.KEY_DEPTH))

        addSection(R.string.ai_group_glass)
        if (player) {
            addTextRow(getString(R.string.ai_player_no_glass)) {}
        } else {
            addTextRow(getString(R.string.ai_glass_row)) {
                startActivity(
                    Intent(this, LiquidGlassSettingsActivity::class.java)
                        .putExtra(LiquidGlassSettingsActivity.EXTRA_AIKU, true)
                )
            }
        }

        addSection(R.string.ai_group_eyes)
        addChoice(AikuStyle.choice(AikuStyle.KEY_EYES))
        if (player && config.colorfulXEnabled) {
            addDisabledRow(R.string.ai_eye_color, R.string.ai_cx_eye_note)
        } else {
            addColor(AikuStyle.KEY_EYE_COLOR, R.string.ai_eye_color)
        }
        AikuStyle.sliders.filter { it.group == R.string.ai_group_eyes }.forEach { addSlider(it) }

        addSection(R.string.ai_group_bubble)
        addChoice(AikuStyle.choice(AikuStyle.KEY_BUBBLE_POS))
        addSlider(AikuStyle.slider(AikuStyle.KEY_BUBBLE_X))
        addSlider(AikuStyle.slider(AikuStyle.KEY_BUBBLE_Y))
        addChoice(AikuStyle.choice(AikuStyle.KEY_BUBBLE_STYLE))
        addSlider(AikuStyle.slider(AikuStyle.KEY_BUBBLE_TEXT))

        if (!player) {
            // Aiku in the player has its own on/off switch and its own copy of all these settings.
            addSection(R.string.ai_group_player)
            val playerKey = AikuStyle.key(AikuStyle.KEY_ENABLED, true)
            val playerSwitch = Switch(this).apply {
                setText(R.string.ai_player_show)
                setTextColor(getProperTextColor())
                isChecked = config.getAikuValue(playerKey, 0) == 1
                setPadding(dp(16), dp(12), dp(16), dp(12))
                setOnCheckedChangeListener { _, checked ->
                    config.setAikuValue(playerKey, if (checked) 1 else 0)
                }
            }
            holder.addView(playerSwitch)
            addTextRow(getString(R.string.ai_player_row)) {
                startActivity(
                    Intent(this, AikuSettingsActivity::class.java)
                        .putExtra(EXTRA_PLAYER, true)
                )
            }
        }

        addTextRow(getString(R.string.ai_crash_report)) { showCrashReport() }

        val reset = Button(this).apply {
            setText(R.string.bb_reset_default)
            setOnClickListener {
                config.resetAikuValues(player)
                buildRows()
                refreshPreview(false)
            }
        }
        holder.addView(reset)

        updateTextColors(holder)
    }

    companion object {
        const val EXTRA_PLAYER = "player"
    }
}
