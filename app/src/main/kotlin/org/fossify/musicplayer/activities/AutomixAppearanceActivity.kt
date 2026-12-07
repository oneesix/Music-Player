package org.fossify.musicplayer.activities

import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.updateTextColors
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.models.RadioItem
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityArtistPageSettingsBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.AUTOMIX_ART_AFTER
import org.fossify.musicplayer.helpers.AUTOMIX_ART_WHOLE

/** Settings > Appearance > Automix: what the player screen shows while Automix blends two songs. */
class AutomixAppearanceActivity : SimpleControllerActivity() {

    // The same plain scrolling page the artist page settings use.
    private val binding by viewBinding(ActivityArtistPageSettingsBinding::inflate)

    private var styleRow: View? = null
    private var styleValue: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        setupEdgeToEdge(padBottomSystem = listOf(binding.apSettingsScrollview))
        setupMaterialScrollListener(binding.apSettingsScrollview, binding.apSettingsAppbar)
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.apSettingsAppbar, NavigationIcon.Arrow)
        buildRows()
    }

    private fun buildRows() {
        val holder = binding.apSettingsHolder
        holder.removeAllViews()
        val pad = (16 * resources.displayMetrics.density).toInt()

        holder.addView(buildSwitch(R.string.automix_art_transition, R.string.automix_art_transition_subtitle, config.automixArtTransition, pad) {
            config.automixArtTransition = it
            updateStyleRow()
        })

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, pad / 2)
            val ripple = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
            setBackgroundResource(ripple.resourceId)
            setOnClickListener { if (config.automixArtTransition) pickStyle() }
        }
        row.addView(TextView(this).apply {
            setText(R.string.automix_art_style)
            setTextColor(getProperTextColor())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        })
        val value = TextView(this).apply {
            setTextColor(getProperTextColor())
            alpha = 0.7f
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }
        row.addView(value)
        holder.addView(row)
        styleRow = row
        styleValue = value
        updateStyleRow()

        holder.addView(buildSwitch(R.string.automix_mini_art_transition, R.string.automix_mini_art_transition_subtitle, config.automixMiniArtTransition, pad) {
            config.automixMiniArtTransition = it
        })

        updateTextColors(holder)
    }

    private fun buildSwitch(titleRes: Int, subtitleRes: Int, checked: Boolean, pad: Int, onChange: (Boolean) -> Unit): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(Switch(this).apply {
            setText(titleRes)
            setTextColor(getProperTextColor())
            isChecked = checked
            setPadding(pad, pad / 2, pad, pad / 4)
            setOnCheckedChangeListener { _, isOn -> onChange(isOn) }
        })
        box.addView(TextView(this).apply {
            setText(subtitleRes)
            setTextColor(getProperTextColor())
            alpha = 0.7f
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(pad, 0, pad, pad / 2)
        })
        return box
    }

    private fun styleLabel(style: Int) = getString(
        if (style == AUTOMIX_ART_WHOLE) R.string.automix_art_style_whole else R.string.automix_art_style_after
    )

    private fun updateStyleRow() {
        styleValue?.text = styleLabel(config.automixArtStyle)
        styleRow?.alpha = if (config.automixArtTransition) 1f else 0.4f
    }

    private fun pickStyle() {
        val items = arrayListOf(
            RadioItem(AUTOMIX_ART_WHOLE, styleLabel(AUTOMIX_ART_WHOLE)),
            RadioItem(AUTOMIX_ART_AFTER, styleLabel(AUTOMIX_ART_AFTER)),
        )
        RadioGroupDialog(this, items, config.automixArtStyle, R.string.automix_art_style) {
            config.automixArtStyle = it as Int
            updateStyleRow()
        }
    }
}
