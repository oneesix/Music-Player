package org.fossify.musicplayer.activities

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import org.fossify.commons.dialogs.ColorPickerDialog
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.models.RadioItem
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityThemeColorsBinding
import org.fossify.musicplayer.databinding.ItemBarSectionBinding
import org.fossify.musicplayer.databinding.ItemBarSettingBinding
import org.fossify.musicplayer.dialogs.CxShadeDialog
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.toTrack
import org.fossify.musicplayer.helpers.ColorfulX
import org.fossify.musicplayer.helpers.CxSong
import org.fossify.musicplayer.helpers.CxSongs
import org.fossify.musicplayer.helpers.MeshPresets
import org.fossify.musicplayer.models.Track
import org.fossify.musicplayer.playback.PlaybackService

/**
 * Theme & colors: the library color screen, the second text color and the ColorfulX theme.
 * With a song loaded, color changes are saved for that song (switch) or as the default.
 */
class ThemeColorsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityThemeColorsBinding::inflate)
    private val holder get() = binding.themeColorsHolder

    private var track: Track? = null
    private var cover: Bitmap? = null
    private var perSong = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        setupEdgeToEdge(padBottomSystem = listOf(binding.themeColorsScrollview))
        setupMaterialScrollListener(binding.themeColorsScrollview, binding.themeColorsAppbar)
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.themeColorsAppbar, NavigationIcon.Arrow)
        track = PlaybackService.currentMediaItem?.toTrack()
        cover = null
        build()
        val current = track ?: return
        ColorfulX.loadCover(this, current) { bitmap ->
            if (!isDestroyed && track?.mediaStoreId == current.mediaStoreId) {
                cover = bitmap
                build()
            }
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun currentSong(): CxSong? {
        val t = track ?: return null
        if (!perSong) {
            return null
        }
        return CxSongs.get(this, CxSongs.key(t)) ?: CxSong(t.title, t.artist)
    }

    private fun saveSong(song: CxSong) {
        val t = track ?: return
        CxSongs.put(this, CxSongs.key(t), song)
    }

    private fun setAdjust(index: Int, value: Float) {
        val song = currentSong()
        if (song != null) {
            val values = (song.adj ?: ColorfulX.globalAdjust(this)).copyOf()
            values[index] = value
            song.adj = values
            saveSong(song)
        } else {
            config.setCx(ColorfulX.ADJ_KEYS[index], value)
        }
    }

    private fun themeColorValue(key: String): Int? {
        val song = currentSong()
        if (key == "primary") {
            return song?.primary ?: song?.text ?: config.getCxColor("primary") ?: config.getCxColor("text")
        }
        return song?.second ?: config.getCxColor(key)
    }

    private fun setThemeColor(key: String, color: Int?) {
        val song = currentSong()
        if (song != null) {
            if (key == "primary") {
                song.primary = color
                song.text = null
            } else {
                song.second = color
            }
            saveSong(song)
        } else {
            config.setCxColor(key, color)
            if (key == "primary") config.setCxColor("text", null)
        }
    }

    private fun build() {
        holder.removeAllViews()
        val cfg = config

        addSection(R.string.tc_section_colors)
        addClickRow(getString(org.fossify.commons.R.string.customize_colors), null, null) { startCustomizationActivity() }
        addSwitch(getString(R.string.st_separate), cfg.useSecondTextColor) {
            cfg.useSecondTextColor = it
            build()
        }
        addClickRow(getString(R.string.st_color), null, cfg.secondTextColor, cfg.useSecondTextColor) {
            ColorPickerDialog(this, cfg.secondTextColor) { wasPositivePressed, color ->
                if (wasPositivePressed) {
                    cfg.secondTextColor = color
                    build()
                }
            }
        }

        buildMesh()

        addSection(R.string.tc_cx_section)
        addSwitch(getString(R.string.tc_cx_use), cfg.colorfulXEnabled) {
            cfg.colorfulXEnabled = it
            build()
        }
        if (cfg.colorfulXEnabled) {
            buildColorfulX()
        }
        updateTextColors(holder)
    }

    /**
     * Mesh (AMLL) background. It works without ColorfulX and has its own settings: preset (or a random
     * one for every cover), flow speed, the primary and second text colors, and the blend effects.
     * The colors come from the cover of every song, as the mesh shows it.
     */
    private fun buildMesh() {
        val cfg = config
        addSection(R.string.tc_mesh_section)
        addSwitch(getString(R.string.tc_mesh_use), cfg.meshEnabled) {
            cfg.meshEnabled = it
            build()
        }
        if (!cfg.meshEnabled) {
            return
        }
        val presets = MeshPresets.all
        fun label(preset: Int) = if (preset in presets.indices) {
            getString(R.string.tc_mesh_preset_n, preset + 1, presets[preset].width, presets[preset].height)
        } else {
            getString(R.string.tc_mesh_random)
        }
        addClickRow(getString(R.string.tc_mesh_preset), label(cfg.meshPreset), null) {
            // Item 0 is "random", item N is preset N - 1.
            val items = ArrayList<RadioItem>()
            items.add(RadioItem(0, label(-1)))
            presets.indices.forEach { items.add(RadioItem(it + 1, label(it))) }
            val checked = if (cfg.meshPreset in presets.indices) cfg.meshPreset + 1 else 0
            RadioGroupDialog(this, items, checked) {
                cfg.meshPreset = (it as Int) - 1
                build()
            }
        }
        addSlider(getString(R.string.tc_mesh_flow), 0f, 4f, 0.1f, cfg.meshFlow, "%.1f") { cfg.meshFlow = it }

        val resolved = ColorfulX.resolveMesh(this, cover)
        addClickRow(
            getString(R.string.tc_primary),
            getString(if (cfg.meshPrimaryColor != null) R.string.tc_custom else R.string.tc_auto),
            resolved.theme.primary
        ) {
            CxShadeDialog(
                this, resolved.palette, cover,
                { picked ->
                    cfg.meshPrimaryColor = picked
                    build()
                },
                {
                    cfg.meshPrimaryColor = null
                    build()
                }
            )
        }
        addClickRow(
            getString(R.string.tc_second),
            getString(if (cfg.meshSecondColor != null) R.string.tc_custom else R.string.tc_auto),
            resolved.theme.second
        ) {
            CxShadeDialog(
                this, resolved.palette, cover,
                { picked ->
                    cfg.meshSecondColor = picked
                    build()
                },
                {
                    cfg.meshSecondColor = null
                    build()
                }
            )
        }
        addBlendGroup(
            R.string.tc_blend_primary,
            cfg.meshBlendPrimary, { cfg.meshBlendPrimary = it },
            cfg.meshBlendPrimaryDodge, { cfg.meshBlendPrimaryDodge = it },
            cfg.meshBlendPrimaryAlpha, { cfg.meshBlendPrimaryAlpha = it },
            cfg.meshBlendPrimaryLevel, { cfg.meshBlendPrimaryLevel = it }
        )
        addBlendGroup(
            R.string.tc_blend_second,
            cfg.meshBlendSecond, { cfg.meshBlendSecond = it },
            cfg.meshBlendSecondDodge, { cfg.meshBlendSecondDodge = it },
            cfg.meshBlendSecondAlpha, { cfg.meshBlendSecondAlpha = it },
            cfg.meshBlendSecondLevel, { cfg.meshBlendSecondLevel = it }
        )
        addButton(R.string.tc_mesh_reset) {
            cfg.resetMesh()
            build()
        }
    }

    private fun buildColorfulX() {
        val cfg = config
        val t = track
        if (t != null) {
            addSwitch(getString(R.string.tc_cx_song_only) + ": " + t.title, perSong) {
                perSong = it
                build()
            }
        }

        addClickRow(
            getString(R.string.tc_cx_source),
            getString(if (cfg.cxSourcePreset) R.string.tc_cx_source_preset else R.string.tc_cx_source_album),
            null
        ) {
            val items = arrayListOf(
                RadioItem(0, getString(R.string.tc_cx_source_album)),
                RadioItem(1, getString(R.string.tc_cx_source_preset))
            )
            RadioGroupDialog(this, items, if (cfg.cxSourcePreset) 1 else 0) {
                cfg.cxSourcePreset = (it as Int) == 1
                build()
            }
        }
        addClickRow(getString(R.string.tc_cx_colors), cfg.cxColorCount.toString(), null) {
            val items = arrayListOf(RadioItem(3, "3"), RadioItem(4, "4"))
            RadioGroupDialog(this, items, cfg.cxColorCount) {
                cfg.cxColorCount = it as Int
                build()
            }
        }
        if (cfg.cxSourcePreset) {
            addClickRow(getString(R.string.tc_cx_preset), ColorfulX.presetLabel(cfg.cxPreset), null) {
                val keys = ColorfulX.presets.keys.toList()
                val items = ArrayList(keys.mapIndexed { i, k -> RadioItem(i, ColorfulX.presetLabel(k)) })
                RadioGroupDialog(this, items, keys.indexOf(cfg.cxPreset).coerceAtLeast(0)) {
                    cfg.cxPreset = keys[it as Int]
                    build()
                }
            }
        }

        addSlider(getString(R.string.tc_cx_speed), 0f, 10f, 0.1f, cfg.getCx("speed", 1f), "%.1f") { cfg.setCx("speed", it) }
        addSlider(getString(R.string.tc_cx_bias), 0.00001f, 0.01f, 0.00001f, cfg.getCx("bias", 0.01f), "%.5f") { cfg.setCx("bias", it) }
        addSlider(getString(R.string.tc_cx_noise), 0f, 64f, 1f, cfg.getCx("noise", 1f), "%.0f") { cfg.setCx("noise", it) }
        addSlider(getString(R.string.tc_cx_transition), 0f, 10f, 0.1f, cfg.getCx("transition", 3.5f), "%.1f") { cfg.setCx("transition", it) }
        addSlider(getString(R.string.tc_cx_scale), 0.001f, 2f, 0.001f, cfg.getCx("scale", 1f), "%.3f") { cfg.setCx("scale", it) }

        addSlider(getString(R.string.tc_cx_power), 1f, 8f, 0.1f, cfg.getCx("power", 4f), "%.1f") { cfg.setCx("power", it) }
        addClickRow(
            getString(R.string.tc_cx_motion),
            getString(if (cfg.cxMotion == 1) R.string.tc_cx_motion_rect else R.string.tc_cx_motion_random),
            null
        ) {
            val items = arrayListOf(
                RadioItem(0, getString(R.string.tc_cx_motion_random)),
                RadioItem(1, getString(R.string.tc_cx_motion_rect))
            )
            RadioGroupDialog(this, items, cfg.cxMotion) {
                cfg.cxMotion = it as Int
                build()
            }
        }
        if (cfg.cxMotion == 1) {
            addSlider(getString(R.string.tc_cx_inset), -0.3f, 0.45f, 0.01f, cfg.getCx("inset", 0.1f), "%.2f") { cfg.setCx("inset", it) }
            addSlider(getString(R.string.tc_cx_corner), 0f, 0.5f, 0.01f, cfg.getCx("radius", 0.18f), "%.2f") { cfg.setCx("radius", it) }
            addClickRow(
                getString(R.string.tc_cx_direction),
                getString(if (cfg.cxDirection < 0) R.string.tc_cx_dir_ccw else R.string.tc_cx_dir_cw),
                null
            ) {
                val items = arrayListOf(
                    RadioItem(0, getString(R.string.tc_cx_dir_cw)),
                    RadioItem(1, getString(R.string.tc_cx_dir_ccw))
                )
                RadioGroupDialog(this, items, if (cfg.cxDirection < 0) 1 else 0) {
                    cfg.cxDirection = if ((it as Int) == 1) -1 else 1
                    build()
                }
            }
            addSlider(getString(R.string.tc_cx_move), 0f, 1f, 0.01f, cfg.getCx("move", 0.25f), "%.2f") { cfg.setCx("move", it) }
            addSlider(getString(R.string.tc_cx_response), 0f, 2f, 0.01f, cfg.getCx("response", 0.5f), "%.2f") { cfg.setCx("response", it) }
        }

        val limits = intArrayOf(0, 15, 30, 60, 120)
        addClickRow(
            getString(R.string.tc_cx_frame),
            if (cfg.cxFrameLimit == 0) getString(R.string.tc_cx_unlimited) else cfg.cxFrameLimit.toString(),
            null
        ) {
            val items = ArrayList(limits.mapIndexed { i, v -> RadioItem(i, if (v == 0) getString(R.string.tc_cx_unlimited) else v.toString()) })
            RadioGroupDialog(this, items, limits.indexOf(cfg.cxFrameLimit).coerceAtLeast(0)) {
                cfg.cxFrameLimit = limits[it as Int]
                build()
            }
        }
        addSwitch(getString(R.string.tc_cx_repeat), cfg.cxRepeat) { cfg.cxRepeat = it }
        addSwitch(getString(R.string.tc_cx_freeze), cfg.cxFreeze) { cfg.cxFreeze = it }
        addSwitch(getString(R.string.tc_cx_autotext), cfg.cxAutoText) {
            cfg.cxAutoText = it
            build()
        }

        addSection(R.string.tc_adj_section)
        val adj = currentSong()?.adj ?: ColorfulX.globalAdjust(this)
        addSlider(getString(R.string.tc_adj_light), -1f, 1f, 0.01f, adj[0], "%.2f") { setAdjust(0, it) }
        addSlider(getString(R.string.tc_adj_sat), 0f, 2f, 0.01f, adj[1], "%.2f") { setAdjust(1, it) }
        addSlider(getString(R.string.tc_adj_vib), -1f, 1f, 0.01f, adj[2], "%.2f") { setAdjust(2, it) }
        addSlider(getString(R.string.tc_adj_con), 0.5f, 1.5f, 0.01f, adj[3], "%.2f") { setAdjust(3, it) }
        addSlider(getString(R.string.tc_adj_hue), -180f, 180f, 1f, adj[4], "%.0f") { setAdjust(4, it) }

        val extracted = cover?.let { ColorfulX.extractPalette(it, cfg.cxColorCount) }
        val resolved = ColorfulX.resolve(this, extracted, currentSong())

        addSection(R.string.tc_theme_section)
        listOf(
            "primary" to R.string.tc_primary,
            "second" to R.string.tc_second
        ).forEach { (key, label) ->
            val color = if (key == "primary") resolved.theme.primary else resolved.theme.second
            val custom = themeColorValue(key) != null
            addClickRow(getString(label), getString(if (custom) R.string.tc_custom else R.string.tc_auto), color) {
                CxShadeDialog(
                    this, resolved.palette, cover,
                    { picked ->
                        setThemeColor(key, picked)
                        build()
                    },
                    {
                        setThemeColor(key, null)
                        build()
                    }
                )
            }
        }

        addBlendGroup(
            R.string.tc_blend_primary,
            cfg.blendPrimary, { cfg.blendPrimary = it },
            cfg.blendPrimaryDodge, { cfg.blendPrimaryDodge = it },
            cfg.blendPrimaryAlpha, { cfg.blendPrimaryAlpha = it },
            cfg.blendPrimaryLevel, { cfg.blendPrimaryLevel = it }
        )
        addBlendGroup(
            R.string.tc_blend_second,
            cfg.blendSecond, { cfg.blendSecond = it },
            cfg.blendSecondDodge, { cfg.blendSecondDodge = it },
            cfg.blendSecondAlpha, { cfg.blendSecondAlpha = it },
            cfg.blendSecondLevel, { cfg.blendSecondLevel = it }
        )

        val song = currentSong()
        if (song != null && extracted != null && !cfg.cxSourcePreset) {
            addSection(R.string.tc_palette_section)
            addPaletteRow(extracted, resolved.palette, song)
        }

        addSection(R.string.tc_songs_title)
        addClickRow(getString(R.string.tc_songs), CxSongs.all(this).size.toString(), null) {
            startActivity(Intent(this, ColorfulXSongsActivity::class.java))
        }
        if (t != null && CxSongs.get(this, CxSongs.key(t)) != null) {
            addButton(R.string.tc_reset_song) {
                CxSongs.remove(this, CxSongs.key(t))
                build()
            }
        }
        addButton(R.string.tc_reset_all) {
            cfg.resetColorfulX()
            build()
        }
    }

    /** Switch, mode, intensity and dodge strength of one blend effect. The rest shows when it is on. */
    private fun addBlendGroup(
        label: Int,
        on: Boolean, setOn: (Boolean) -> Unit,
        dodge: Boolean, setDodge: (Boolean) -> Unit,
        alpha: Float, setAlpha: (Float) -> Unit,
        level: Int, setLevel: (Int) -> Unit
    ) {
        addSwitch(getString(label), on) {
            setOn(it)
            build()
        }
        if (!on) {
            return
        }
        addClickRow(
            getString(R.string.tc_blend_mode),
            getString(if (dodge) R.string.tc_blend_dodge else R.string.tc_blend_add),
            null
        ) {
            val items = arrayListOf(
                RadioItem(0, getString(R.string.tc_blend_add)),
                RadioItem(1, getString(R.string.tc_blend_dodge))
            )
            RadioGroupDialog(this, items, if (dodge) 1 else 0) {
                setDodge((it as Int) == 1)
                build()
            }
        }
        addSlider(getString(R.string.tc_blend_alpha), 0.2f, 1f, 0.01f, alpha, "%.2f") { setAlpha(it) }
        addSlider(
            getString(R.string.tc_blend_level), 100f, 238f, 1f, level.toFloat(), "%.0f",
            { String.format("%.1fx", 255f / (255f - it)) }
        ) { setLevel(Math.round(it)) }
    }

    private fun addPaletteRow(extracted: List<Int>, shown: List<Int>, song: CxSong) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        for (i in 0 until minOf(extracted.size, shown.size)) {
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(8).toFloat()
                    setColor(shown[i])
                    setStroke(dp(2), getProperTextColor())
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(3), 0, dp(3), 0) }
                setOnClickListener {
                    CxShadeDialog(
                        this@ThemeColorsActivity, listOf(extracted[i]), cover,
                        { picked ->
                            song.palette[i] = picked
                            saveSong(song)
                            build()
                        },
                        {
                            song.palette[i] = null
                            saveSong(song)
                            build()
                        }
                    )
                }
            }
            row.addView(swatch)
        }
        holder.addView(row)
    }

    private fun addSection(labelRes: Int) {
        val section = ItemBarSectionBinding.inflate(layoutInflater, holder, false)
        section.barSectionLabel.setText(labelRes)
        section.barSectionLabel.setTextColor(getProperPrimaryColor())
        holder.addView(section.root)
    }

    private fun addButton(textRes: Int, onClick: () -> Unit) {
        val button = Button(this).apply {
            setText(textRes)
            setOnClickListener { onClick() }
        }
        holder.addView(button)
    }

    private fun addSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val toggle = Switch(this).apply {
            text = label
            setTextColor(getProperTextColor())
            isChecked = checked
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        holder.addView(toggle)
    }

    private fun addClickRow(label: String, value: String?, swatch: Int?, enabled: Boolean = true, onClick: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            alpha = if (enabled) 1f else 0.4f
            setOnClickListener {
                if (enabled) {
                    onClick()
                }
            }
        }
        val labelView = TextView(this).apply {
            text = label
            setTextColor(getProperTextColor())
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(labelView)
        if (value != null) {
            val valueView = TextView(this).apply {
                text = value
                alpha = 0.7f
                setTextColor(getProperTextColor())
            }
            row.addView(valueView)
        }
        if (swatch != null) {
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(swatch)
                    setStroke(dp(2), getProperTextColor())
                }
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            }
            row.addView(dot)
        }
        holder.addView(row)
    }

    private fun addSlider(
        label: String, min: Float, max: Float, step: Float, value: Float, format: String,
        show: ((Float) -> String)? = null, onChange: (Float) -> Unit
    ) {
        val row = ItemBarSettingBinding.inflate(layoutInflater, holder, false)
        val steps = Math.round((max - min) / step)
        row.barSettingLabel.text = label
        row.barSettingSeekbar.max = steps
        row.barSettingSeekbar.progress = Math.round((value - min) / step).coerceIn(0, steps)
        row.barSettingValue.text = show?.invoke(value) ?: String.format(format, value)
        row.barSettingSeekbar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) {
                    return
                }
                val v = min + progress * step
                row.barSettingValue.text = show?.invoke(v) ?: String.format(format, v)
                onChange(v)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        holder.addView(row.root)
    }
}
