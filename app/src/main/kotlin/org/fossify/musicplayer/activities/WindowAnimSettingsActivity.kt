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

        var lastGroup = 0
        WindowAnim.settings.forEach { setting ->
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

        val autoTest = Button(this).apply {
            text = "Run auto test (page, pop-up, player)"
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
        val current = config.getWindowAnimValue(WindowAnim.KEY_BACKDROP, WindowAnim.BACKDROP_DIM)
        val currentLabel = WindowAnim.backdrops.firstOrNull { it.first == current }?.second ?: R.string.wa_backdrop_dim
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
