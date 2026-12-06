package org.fossify.musicplayer.activities

import android.content.Intent
import android.os.Bundle
import org.fossify.commons.dialogs.ConfirmationDialog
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
import androidx.activity.result.contract.ActivityResultContracts
import org.fossify.musicplayer.automix.AnalysisLog
import org.fossify.musicplayer.automix.AutomixAnalyzer
import org.fossify.musicplayer.automix.AutomixDebug
import org.fossify.musicplayer.helpers.AUTOMIX_BALANCED
import org.fossify.musicplayer.helpers.AUTOMIX_EFFICIENT
import org.fossify.musicplayer.helpers.AUTOMIX_PERFORMANCE_MODE
import org.fossify.musicplayer.helpers.AutomixModels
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
        setupCustomizeWidgetColors()
        setupTopBar()
        setupBottomBar()
        setupPlayerSettings()
        setupLiquidGlass()
        setupHazeBlur()
        setupWindowAnimation()
        setupArtistPage()
        setupAiku()
        setupAikuSpace()
        setupAutomix()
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
            binding.settingsFeatureLabel,
            binding.settingsGeneralSettingsLabel
        ).forEach {
            it.setTextColor(getProperPrimaryColor())
        }
    }

    override fun onPause() {
        super.onPause()
        AutomixModels.removeListener(automixListener)
    }

    private val automixListener: (AutomixModels.State) -> Unit = { updateAutomixModelRow() }

    private var automixTestText: String? = null
    private var automixTestRunning = false

    private val pickAutomixTestTrack =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) runAutomixTest(uri)
        }

    private fun showAutomixTest(text: String?) {
        automixTestText = text
        binding.settingsAutomixTest.text = text ?: getString(R.string.automix_test_hint)
    }

    private fun runAutomixTest(uri: android.net.Uri) {
        if (automixTestRunning) return
        automixTestRunning = true
        showAutomixTest(getString(R.string.automix_test_running))
        val threads = AutomixAnalyzer.threadsFor(config.automixPerformance)
        Thread {
            var failed = false
            val text = try {
                val report = AutomixAnalyzer.analyze(applicationContext, uri, threads)
                formatAutomixReport(report)
            } catch (e: Throwable) {
                failed = true
                AnalysisLog.warn("Analysis failed", e)
                getString(R.string.automix_test_failed, e.message ?: e.javaClass.simpleName)
            }
            runOnUiThread {
                automixTestRunning = false
                if (!isDestroyed) {
                    showAutomixTest(text)
                    if (failed) copyAutomixDebug()
                }
            }
        }.start()
    }

    private fun copyAutomixDebug() {
        val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(
            android.content.ClipData.newPlainText("Automix debug", AutomixDebug.report(applicationContext))
        )
        toast(R.string.automix_debug_copied)
    }

    private fun formatAutomixReport(report: AutomixAnalyzer.Report): String {
        fun clock(seconds: Double): String {
            val total = seconds.toInt()
            return "%d:%02d".format(total / 60, total % 60)
        }

        fun bpm(value: Double?) = value?.let { "%.1f".format(it) } ?: "-"
        var text = getString(
            R.string.automix_test_result,
            clock(report.durationSeconds),
            bpm(report.bpm),
            bpm(report.gridBpm),
            report.beats,
            report.downbeats,
            report.key.ifEmpty { "-" },
            report.tookMs / 1000.0
        )
        if (report.analysedSeconds + 1 < report.durationSeconds) {
            text += "\n" + getString(R.string.automix_test_truncated, clock(report.analysedSeconds))
        }
        return text
    }

    private fun setupAutomix() = binding.apply {
        AutomixModels.refresh(applicationContext)
        AutomixModels.addListener(automixListener)

        settingsAutomix.isChecked = config.automixEnabled
        updateAutomixOptions()
        settingsAutomixHolder.setOnClickListener {
            val enabled = !config.automixEnabled
            config.automixEnabled = enabled
            settingsAutomix.isChecked = enabled
            updateAutomixOptions()
            if (enabled) AutomixModels.download(applicationContext)
        }

        settingsAutomixArt.isChecked = config.automixArtTransition
        settingsAutomixArtHolder.setOnClickListener {
            settingsAutomixArt.toggle()
            config.automixArtTransition = settingsAutomixArt.isChecked
        }

        settingsAutomixMiniArt.isChecked = config.automixMiniArtTransition
        settingsAutomixMiniArtHolder.setOnClickListener {
            settingsAutomixMiniArt.toggle()
            config.automixMiniArtTransition = settingsAutomixMiniArt.isChecked
        }

        // Placeholder: switched on once the app can show synced lyrics.
        settingsAutomixLyrics.isChecked = false
        settingsAutomixLyrics.isEnabled = false
        settingsAutomixLyricsHolder.isEnabled = false
        settingsAutomixLyricsHolder.isClickable = false
        settingsAutomixLyricsHolder.alpha = 0.5f

        arrayOf(
            settingsAutomixSubtitle,
            settingsAutomixArtSubtitle,
            settingsAutomixMiniArtSubtitle,
            settingsAutomixLyricsSubtitle
        ).forEach { it.alpha = 0.6f }

        settingsAutomixModelHolder.setOnClickListener { onAutomixModelClick() }
        settingsAutomixPerformanceHolder.setOnClickListener { pickAutomixPerformance() }
        settingsAutomixTestHolder.setOnClickListener {
            if (!automixTestRunning) pickAutomixTestTrack.launch(arrayOf("audio/*"))
        }
        settingsAutomixTestHolder.setOnLongClickListener {
            copyAutomixDebug()
            true
        }
        showAutomixTest(automixTestText)
        updateAutomixModelRow()
        updateAutomixPerformanceRow()
    }

    private fun updateAutomixOptions() = binding.apply {
        settingsAutomixOptions.beVisibleIf(config.automixEnabled)
        settingsAutomixSubtitle.setText(
            if (config.automixEnabled) R.string.automix_enabled_subtitle else R.string.automix_disabled_subtitle
        )
    }

    private fun updateAutomixModelRow() {
        val mb = (AutomixModels.totalBytes / 1_000_000).toInt()
        binding.settingsAutomixModel.text = when (val state = AutomixModels.state) {
            is AutomixModels.State.Downloading -> getString(R.string.automix_models_downloading, mb, state.percent)
            AutomixModels.State.Failed -> getString(R.string.automix_models_failed)
            AutomixModels.State.Ready -> getString(R.string.automix_model_ready, mb)
            AutomixModels.State.Missing -> getString(R.string.automix_model_missing, mb)
        }
        binding.settingsAutomixTestHolder.beVisibleIf(AutomixModels.state == AutomixModels.State.Ready)
    }

    private fun onAutomixModelClick() {
        when (AutomixModels.state) {
            AutomixModels.State.Ready -> {
                val mb = (AutomixModels.totalBytes / 1_000_000).toInt()
                ConfirmationDialog(this, getString(R.string.automix_model_delete_warning, mb)) {
                    AutomixModels.delete(applicationContext)
                    config.automixEnabled = false
                    binding.settingsAutomix.isChecked = false
                    updateAutomixOptions()
                }
            }

            is AutomixModels.State.Downloading -> Unit
            else -> AutomixModels.download(applicationContext)
        }
    }

    private fun updateAutomixPerformanceRow() {
        binding.settingsAutomixPerformance.setText(
            when (config.automixPerformance) {
                AUTOMIX_EFFICIENT -> R.string.automix_mode_efficient_short
                AUTOMIX_PERFORMANCE_MODE -> R.string.automix_mode_performance_short
                else -> R.string.automix_mode_balanced_short
            }
        )
    }

    private fun pickAutomixPerformance() {
        val items = arrayListOf(
            RadioItem(AUTOMIX_EFFICIENT, getString(R.string.automix_mode_efficient)),
            RadioItem(AUTOMIX_BALANCED, getString(R.string.automix_mode_balanced)),
            RadioItem(AUTOMIX_PERFORMANCE_MODE, getString(R.string.automix_mode_performance))
        )
        RadioGroupDialog(this, items, config.automixPerformance, R.string.automix_performance) {
            config.automixPerformance = it as Int
            updateAutomixPerformanceRow()
            if (it == AUTOMIX_PERFORMANCE_MODE) toast(R.string.automix_performance_warning)
        }
    }

    private fun setupCustomizeColors() = binding.apply {
        settingsColorCustomizationHolder.setOnClickListener {
            startActivity(Intent(this@SettingsActivity, ThemeColorsActivity::class.java))
        }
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

    private fun setupArtistPage() {
        binding.settingsArtistPageHolder.setOnClickListener {
            startActivity(Intent(this, ArtistPageSettingsActivity::class.java))
        }
    }

    private fun setupAiku() {
        binding.settingsAikuHolder.setOnClickListener {
            startActivity(Intent(this, AikuSettingsActivity::class.java))
        }
    }

    private fun setupAikuSpace() {
        binding.settingsAikuSpaceHolder.setOnClickListener {
            startActivity(Intent(this, AikuSpaceActivity::class.java))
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
