package org.fossify.musicplayer.activities

import org.fossify.commons.dialogs.ColorPickerDialog
import android.graphics.drawable.GradientDrawable
import android.content.Intent
import android.os.Bundle
import org.fossify.commons.dialogs.RadioGroupDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.IS_CUSTOMIZING_COLORS
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.helpers.isTiramisuPlus
import org.fossify.commons.models.RadioItem
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivitySettingsBinding
import org.fossify.musicplayer.dialogs.ManageVisibleTabsDialog
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.extensions.sendCommand
import org.fossify.musicplayer.helpers.SHOW_FILENAME_ALWAYS
import org.fossify.musicplayer.helpers.SHOW_FILENAME_IF_UNAVAILABLE
import org.fossify.musicplayer.helpers.SHOW_FILENAME_NEVER
import org.fossify.musicplayer.playback.CustomCommands
import java.util.Locale
import kotlin.system.exitProcess

class SettingsActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivitySettingsBinding::inflate)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        setupEdgeToEdge(padBottomSystem = listOf(binding.settingsNestedScrollview))
        setupMaterialScrollListener(binding.settingsNestedScrollview, binding.settingsAppbar)
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.settingsAppbar, NavigationIcon.Arrow)

        setupCustomizeColors()
        setupSecondTextColor()
        setupCustomizeWidgetColors()
        setupTopBar()
        setupBottomBar()
        setupPlayerSettings()
        setupLiquidGlass()
        setupHazeBlur()
        setupWindowAnimation()
        setupUseEnglish()
        setupLanguage()
        setupManageExcludedFolders()
        setupManageShownTabs()
        setupSwapPrevNext()
        setupReplaceTitle()
        updateTextColors(binding.settingsNestedScrollview)

        arrayOf(
            binding.settingsColorCustomizationSectionLabel,
            binding.settingsAppearanceLabel,
            binding.settingsGeneralSettingsLabel
        ).forEach {
            it.setTextColor(getProperPrimaryColor())
        }
    }

    private fun setupCustomizeColors() = binding.apply {
        settingsColorCustomizationHolder.setOnClickListener {
            startCustomizationActivity()
        }
    }

    private fun setupSecondTextColor() = binding.apply {
        settingsSecondText.isChecked = config.useSecondTextColor
        updateSecondTextColorRow()
        settingsSecondTextHolder.setOnClickListener {
            settingsSecondText.toggle()
            config.useSecondTextColor = settingsSecondText.isChecked
            updateSecondTextColorRow()
        }
        settingsSecondTextColorHolder.setOnClickListener {
            ColorPickerDialog(this@SettingsActivity, config.secondTextColor) { wasPositivePressed, color ->
                if (wasPositivePressed) {
                    config.secondTextColor = color
                    updateSecondTextColorRow()
                }
            }
        }
    }

    private fun updateSecondTextColorRow() {
        val enabled = config.useSecondTextColor
        binding.settingsSecondTextColorHolder.isEnabled = enabled
        binding.settingsSecondTextColorHolder.alpha = if (enabled) 1f else 0.4f
        binding.settingsSecondTextColorPreview.setImageDrawable(
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(config.secondTextColor)
                setStroke((2 * resources.displayMetrics.density).toInt(), getProperTextColor())
            }
        )
    }

    private fun setupCustomizeWidgetColors() {
        binding.settingsWidgetColorCustomizationHolder.setOnClickListener {
            Intent(this, WidgetConfigureActivity::class.java).apply {
                putExtra(IS_CUSTOMIZING_COLORS, true)
                startActivity(this)
            }
        }
    }

    private fun setupTopBar() {
        binding.settingsTopBarHolder.setOnClickListener {
            startActivity(Intent(this, TopBarSettingsActivity::class.java))
        }
    }

    private fun setupBottomBar() {
        binding.settingsBottomBarHolder.setOnClickListener {
            startActivity(Intent(this, BottomBarSettingsActivity::class.java))
        }
    }

    private fun setupLiquidGlass() {
        binding.settingsLiquidGlassHolder.setOnClickListener {
            startActivity(Intent(this, LiquidGlassSettingsActivity::class.java))
        }
    }

    private fun setupHazeBlur() {
        binding.settingsHazeBlurHolder.setOnClickListener {
            startActivity(Intent(this, HazeSettingsActivity::class.java))
        }
    }

    private fun setupWindowAnimation() {
        binding.settingsWindowAnimationHolder.setOnClickListener {
            startActivity(Intent(this, WindowAnimSettingsActivity::class.java))
        }
    }

    private fun setupPlayerSettings() {
        binding.settingsPlayerHolder.setOnClickListener {
            startActivity(Intent(this, PlayerSettingsActivity::class.java))
        }
    }

    private fun setupUseEnglish() = binding.apply {
        settingsUseEnglishHolder.beVisibleIf((config.wasUseEnglishToggled || Locale.getDefault().language != "en") && !isTiramisuPlus())
        settingsUseEnglish.isChecked = config.useEnglish
        settingsUseEnglishHolder.setOnClickListener {
            settingsUseEnglish.toggle()
            config.useEnglish = settingsUseEnglish.isChecked
            exitProcess(0)
        }
    }

    private fun setupLanguage() = binding.apply {
        settingsLanguage.text = Locale.getDefault().displayLanguage
        settingsLanguageHolder.beVisibleIf(isTiramisuPlus())
        settingsLanguageHolder.setOnClickListener {
            launchChangeAppLanguageIntent()
        }
    }

    private fun setupSwapPrevNext() = binding.apply {
        settingsSwapPrevNext.isChecked = config.swapPrevNext
        settingsSwapPrevNextHolder.setOnClickListener {
            settingsSwapPrevNext.toggle()
            config.swapPrevNext = settingsSwapPrevNext.isChecked
        }
    }

    private fun setupReplaceTitle() = binding.apply {
        settingsShowFilename.text = getReplaceTitleText()
        settingsShowFilenameHolder.setOnClickListener {
            val items = arrayListOf(
                RadioItem(SHOW_FILENAME_NEVER, getString(org.fossify.commons.R.string.never)),
                RadioItem(SHOW_FILENAME_IF_UNAVAILABLE, getString(R.string.title_is_not_available)),
                RadioItem(SHOW_FILENAME_ALWAYS, getString(org.fossify.commons.R.string.always))
            )

            RadioGroupDialog(this@SettingsActivity, items, config.showFilename) {
                config.showFilename = it as Int
                settingsShowFilename.text = getReplaceTitleText()
                refreshQueueAndTracks()
            }
        }
    }

    private fun getReplaceTitleText() = getString(
        when (config.showFilename) {
            SHOW_FILENAME_NEVER -> org.fossify.commons.R.string.never
            SHOW_FILENAME_IF_UNAVAILABLE -> R.string.title_is_not_available
            else -> org.fossify.commons.R.string.always
        }
    )

    private fun setupManageShownTabs() = binding.apply {
        settingsManageShownTabsHolder.setOnClickListener {
            ManageVisibleTabsDialog(this@SettingsActivity) { result ->
                val tabsMask = config.showTabs
                if (tabsMask != result) {
                    config.showTabs = result
                    withPlayer {
                        sendCommand(CustomCommands.RELOAD_CONTENT)
                    }
                }
            }
        }
    }

    private fun setupManageExcludedFolders() {
        binding.settingsManageExcludedFoldersHolder.setOnClickListener {
            startActivity(Intent(this, ExcludedFoldersActivity::class.java))
        }
    }
}
