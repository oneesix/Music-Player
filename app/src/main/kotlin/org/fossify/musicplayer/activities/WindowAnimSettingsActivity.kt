package org.fossify.musicplayer.activities

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.getProperBackgroundColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.toast
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.models.RadioItem
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityWindowAnimSettingsBinding
import org.fossify.musicplayer.databinding.ItemBarSectionBinding
import org.fossify.musicplayer.databinding.ItemBarSettingBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.AnimScript
import org.fossify.musicplayer.helpers.AnimTest
import org.fossify.musicplayer.helpers.GlassSetting
import org.fossify.musicplayer.helpers.WindowAnim
import org.fossify.musicplayer.helpers.WindowAnimLog
import org.fossify.musicplayer.helpers.WindowAnimStyle
import org.fossify.musicplayer.helpers.WindowTransition

class WindowAnimSettingsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityWindowAnimSettingsBinding::inflate)
    private val handler = Handler(Looper.getMainLooper())
    private var previewTransition: WindowTransition? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        setupEdgeToEdge(padBottomSystem = listOf(binding.waSettingsScrollview))
        setupMaterialScrollListener(binding.waSettingsScrollview, binding.waSettingsAppbar)
        binding.waPreviewPlay.setOnClickListener { playPreview() }
        binding.waCopyDebug.setOnClickListener { copyDebug() }
        buildRows()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.waSettingsAppbar, NavigationIcon.Arrow)
        applyPreviewColors()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
        previewTransition?.finishNow()
        binding.waPreviewFront.visibility = View.INVISIBLE
    }

    private fun copyDebug() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.wa_title), WindowAnimLog.dump(this)))
        toast(R.string.wa_debug_copied)
    }

    private fun applyPreviewColors() {
        val background = getProperBackgroundColor()
        val text = getProperTextColor()
        binding.waPreviewBack.setBackgroundColor(background)
        binding.waPreviewFront.setBackgroundColor(ColorUtils.blendARGB(background, text, 0.14f))
        binding.waPreviewBackText.setTextColor(text)
        binding.waPreviewFrontText.setTextColor(text)
    }

    /** Opens the sample window over the sample screen, then closes it again, with the current settings. */
    private fun playPreview() {
        handler.removeCallbacksAndMessages(null)
        previewTransition?.finishNow()
        val style = WindowAnimStyle.from(this)
        val front = binding.waPreviewFront
        val back = binding.waPreviewBack
        val host = binding.waPreviewHolder
        front.visibility = View.VISIBLE
        previewTransition = WindowTransition(this, front, back, true, style, WindowAnim.viewBackdrop(host), "PREVIEW open") {
            handler.postDelayed({
                previewTransition = WindowTransition(this, front, back, false, style, WindowAnim.viewBackdrop(host), "PREVIEW close") {
                    front.visibility = View.INVISIBLE
                    previewTransition = null
                }
                previewTransition?.start()
            }, 700L)
        }
        previewTransition?.start()
    }

    private fun addSection(labelRes: Int) {
        val section = ItemBarSectionBinding.inflate(layoutInflater, binding.waSettingsHolder, false)
        section.barSectionLabel.setText(labelRes)
        section.barSectionLabel.setTextColor(getProperPrimaryColor())
        binding.waSettingsHolder.addView(section.root)
    }

    private fun buildRows() {
        val holder = binding.waSettingsHolder
        holder.removeAllViews()
        val pad = (16 * resources.displayMetrics.density).toInt()

        val note = TextView(this).apply {
            setText(R.string.wa_note)
            setTextColor(getProperTextColor())
            alpha = 0.7f
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        holder.addView(note)

        WindowAnim.migrate(config)
        val moreOn = config.getWindowAnimValue(WindowAnim.KEY_MORE, 0) == 1
        var lastGroup = 0
        WindowAnim.settings.forEach { setting ->
            if (setting.group == R.string.wa_group_more && setting.key != WindowAnim.KEY_MORE && !moreOn) {
                return@forEach
            }

            if (setting.group != lastGroup) {
                lastGroup = setting.group
                addSection(setting.group)
            }
            holder.addView(if (setting.type == GlassSetting.SWITCH) buildSwitch(setting, pad) else buildSlider(setting))

            if (setting.key == WindowAnim.KEY_POPUP_MS) {
                addCurveRows(WindowAnim.OPEN, R.string.wa_open_curve)
                addCurveRows(WindowAnim.CLOSE, R.string.wa_close_curve)
            }
            if (setting.key == WindowAnim.KEY_BACK_BLUR) {
                addBackdropRow()
            }
        }

        val reset = Button(this).apply {
            setText(R.string.bb_reset_default)
            setOnClickListener {
                config.resetWindowAnimValues()
                buildRows()
            }
        }
        holder.addView(reset)

        val clearDebug = Button(this).apply {
            setText(R.string.wa_clear_debug)
            setOnClickListener {
                WindowAnimLog.clear()
                toast(R.string.wa_debug_cleared)
            }
        }
        holder.addView(clearDebug)

        addScriptSection(holder, pad)

        val autoTest = Button(this).apply {
            text = "Run old quick test (album page, pop-up, player)"
            setOnClickListener {
                AnimTest.requested = true
                android.widget.Toast.makeText(
                    this@WindowAnimSettingsActivity,
                    "Going to the library. The test starts by itself and copies the result when it ends.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
                startActivity(
                    Intent(this@WindowAnimSettingsActivity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                )
            }
        }
        holder.addView(autoTest)

        updateTextColors(holder)
    }

    private fun infoText(text: String, pad: Int) = TextView(this).apply {
        this.text = text
        setTextColor(getProperTextColor())
        setPadding(pad, pad / 4, pad, pad / 4)
    }

    private fun scriptButton(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun pickNumber(onPicked: (Int) -> Unit) {
        val items = ArrayList((1..12).map { RadioItem(it, "$it") })
        RadioGroupDialog(this, items, 1) { onPicked(it as Int) }
    }

    /** The steps of the automatic test: you build the list, then run it. */
    private fun addScriptSection(holder: android.view.ViewGroup, pad: Int) {
        val title = TextView(this).apply {
            text = "Auto test script"
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(getProperPrimaryColor())
            setPadding(pad, pad, pad, pad / 2)
        }
        holder.addView(title)
        holder.addView(infoText("Starting window: Artist page (the Artists tab, no page open).", pad))

        val steps = AnimScript.steps(this)
        val list = if (steps.isEmpty()) {
            "No steps yet. Add some with the buttons below."
        } else {
            steps.mapIndexed { i, s -> "${i + 1}. ${AnimScript.label(s)}" }.joinToString("\n")
        }
        holder.addView(infoText(list, pad))

        holder.addView(scriptButton("+ Open artist (from the artist list)") {
            pickNumber { AnimScript.save(this, AnimScript.steps(this) + "A$it"); buildRows() }
        })
        holder.addView(scriptButton("+ Open album (on an artist page)") {
            pickNumber { AnimScript.save(this, AnimScript.steps(this) + "L$it"); buildRows() }
        })
        holder.addView(scriptButton("+ Back (close the top page)") {
            AnimScript.save(this, AnimScript.steps(this) + "B")
            buildRows()
        })
        holder.addView(scriptButton("Remove last step") {
            AnimScript.save(this, AnimScript.steps(this).dropLast(1))
            buildRows()
        })
        holder.addView(scriptButton("Clear all steps") {
            AnimScript.save(this, emptyList())
            buildRows()
        })
        holder.addView(scriptButton("Use the example script again") {
            AnimScript.reset(this)
            buildRows()
        })
        holder.addView(scriptButton("Pause after each step: ${AnimScript.pauseMs(this)} ms (tap to change)") {
            val items = ArrayList(listOf(300, 600, 900, 1500, 2500).map { RadioItem(it, "$it ms") })
            RadioGroupDialog(this, items, AnimScript.pauseMs(this)) {
                AnimScript.setPauseMs(this, it as Int)
                buildRows()
            }
        })
        holder.addView(scriptButton("RUN SCRIPT TEST") {
            AnimTest.requestedScript = true
            android.widget.Toast.makeText(
                this,
                "Going to the library. The test starts by itself and copies the result when it ends.",
                android.widget.Toast.LENGTH_LONG
            ).show()
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        })
    }

    private fun addCurveRows(prefix: String, labelRes: Int) {
        val holder = binding.waSettingsHolder
        val index = config.getWindowAnimValue(WindowAnim.curveKey(prefix), WindowAnim.defaultCurve(prefix))
            .coerceIn(0, WindowAnim.curves.lastIndex)
        holder.addView(buildChoiceRow(getString(labelRes), getString(WindowAnim.curves[index].label)) {
            val items = ArrayList(WindowAnim.curves.mapIndexed { i, curve -> RadioItem(i, getString(curve.label)) })
            RadioGroupDialog(this, items, index) {
                config.setWindowAnimValue(WindowAnim.curveKey(prefix), it as Int)
                buildRows()
            }
        })

        if (index == WindowAnim.CURVE_CUSTOM) {
            WindowAnim.customSettings(prefix).forEach { holder.addView(buildSlider(it)) }
        }
    }

    private fun addBackdropRow() {
        val current = config.getWindowAnimValue(WindowAnim.KEY_BACKDROP, WindowAnim.BACKDROP_THEME)
        val currentLabel = WindowAnim.backdrops.firstOrNull { it.first == current }?.second ?: R.string.wa_backdrop_theme
        binding.waSettingsHolder.addView(buildChoiceRow(getString(R.string.wa_backdrop), getString(currentLabel)) {
            val items = ArrayList(WindowAnim.backdrops.map { RadioItem(it.first, getString(it.second)) })
            RadioGroupDialog(this, items, current) {
                config.setWindowAnimValue(WindowAnim.KEY_BACKDROP, it as Int)
                buildRows()
            }
        })
    }

    private fun buildChoiceRow(label: String, value: String, onClick: () -> Unit): View {
        val pad = (16 * resources.displayMetrics.density).toInt()
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.setPadding(pad, pad / 2, pad, pad / 2)
        row.addView(TextView(this).apply {
            text = label
            setTextColor(getProperTextColor())
        })
        row.addView(TextView(this).apply {
            text = value
            setTextColor(getProperTextColor())
            alpha = 0.7f
        })
        row.setOnClickListener { onClick() }
        return row
    }

    private fun buildSwitch(setting: GlassSetting, pad: Int): View {
        return Switch(this).apply {
            setText(setting.label)
            setTextColor(getProperTextColor())
            isChecked = config.getWindowAnimValue(setting.key, setting.def) == 1
            setPadding(pad, pad / 2, pad, pad / 2)
            setOnCheckedChangeListener { _, checked ->
                config.setWindowAnimValue(setting.key, if (checked) 1 else 0)
                if (setting.key == WindowAnim.KEY_MORE) {
                    buildRows()
                }
            }
        }
    }

    private fun buildSlider(setting: GlassSetting): View {
        val row = ItemBarSettingBinding.inflate(layoutInflater, binding.waSettingsHolder, false)
        row.barSettingLabel.setText(setting.label)
        val current = config.getWindowAnimValue(setting.key, setting.def).coerceIn(setting.min, setting.max)
        row.barSettingValue.text = "$current${setting.unit}"
        row.barSettingSeekbar.max = setting.max - setting.min
        row.barSettingSeekbar.progress = current - setting.min
        row.barSettingSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = progress + setting.min
                config.setWindowAnimValue(setting.key, value)
                row.barSettingValue.text = "$value${setting.unit}"
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        return row.root
    }
}
