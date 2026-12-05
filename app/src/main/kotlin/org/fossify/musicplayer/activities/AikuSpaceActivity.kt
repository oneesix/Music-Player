package org.fossify.musicplayer.activities

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.musicplayer.R
import org.fossify.musicplayer.databinding.ActivityAikuSpaceBinding
import org.fossify.musicplayer.databinding.ItemBarSectionBinding
import org.fossify.musicplayer.extensions.config
import org.fossify.musicplayer.helpers.AikuVocab
import kotlin.math.roundToInt

/**
 * Settings - Feature - Aiku space. One activity for three pages, so the back arrow walks back up:
 * Aiku space, then Vocabulary, then Play/pause vocabulary.
 */
class AikuSpaceActivity : SimpleControllerActivity() {

    private val binding by viewBinding(ActivityAikuSpaceBinding::inflate)

    private val page by lazy { intent.getIntExtra(EXTRA_PAGE, PAGE_SPACE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)
        binding.aikuSpaceToolbar.title = getString(
            when (page) {
                PAGE_VOCAB -> R.string.ai_vocab_title
                PAGE_PLAY_PAUSE -> R.string.ai_playpause_vocab
                else -> R.string.ai_space_title
            }
        )
        setupEdgeToEdge(padBottomSystem = listOf(binding.aikuSpaceScrollview))
        setupMaterialScrollListener(binding.aikuSpaceScrollview, binding.aikuSpaceAppbar)
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.aikuSpaceAppbar, NavigationIcon.Arrow)
        buildRows()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun buildRows() {
        binding.aikuSpaceHolder.removeAllViews()
        when (page) {
            PAGE_VOCAB -> addTextRow(getString(R.string.ai_playpause_vocab)) { open(PAGE_PLAY_PAUSE) }
            PAGE_PLAY_PAUSE -> {
                addVocabSection(AikuVocab.PLAY, R.string.ai_vocab_play, R.string.ai_default_play)
                addVocabSection(AikuVocab.PAUSE, R.string.ai_vocab_pause, R.string.ai_default_pause)
                addSection(getString(R.string.ai_vocab_more))
                addTextRow(getString(R.string.ai_vocab_reset)) { confirmReset() }
            }

            else -> addTextRow(getString(R.string.ai_vocab_title)) { open(PAGE_VOCAB) }
        }
    }

    private fun open(page: Int) {
        startActivity(Intent(this, AikuSpaceActivity::class.java).putExtra(EXTRA_PAGE, page))
    }

    private fun addSection(title: String) {
        val section = ItemBarSectionBinding.inflate(layoutInflater, binding.aikuSpaceHolder, false)
        section.barSectionLabel.text = title
        section.barSectionLabel.setTextColor(getProperPrimaryColor())
        binding.aikuSpaceHolder.addView(section.root)
    }

    private fun addTextRow(text: String, alpha: Float = 1f, onClick: (() -> Unit)? = null): TextView {
        val row = TextView(this).apply {
            this.text = text
            this.alpha = alpha
            setTextColor(getProperTextColor())
            textSize = 16f
            setPadding(dp(16), dp(14), dp(16), dp(14))
            if (onClick != null) {
                setOnClickListener { onClick() }
            }
        }
        binding.aikuSpaceHolder.addView(row)
        return row
    }

    private fun addVocabSection(kind: String, titleRes: Int, defaultRes: Int) {
        val words = config.getAikuVocab(kind)
        addSection("${getString(titleRes)} (${words.size})")
        if (words.isEmpty()) {
            addTextRow(getString(R.string.ai_vocab_empty_note, getString(defaultRes)), 0.6f)
        }

        words.forEachIndexed { index, word ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(2), dp(4), dp(2))
            }
            val label = TextView(this).apply {
                text = word
                setTextColor(getProperTextColor())
                textSize = 16f
            }
            row.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val remove = TextView(this).apply {
                text = "\u2715"
                contentDescription = getString(R.string.ai_vocab_remove)
                setTextColor(getProperTextColor())
                textSize = 18f
                gravity = Gravity.CENTER
                setOnClickListener {
                    config.setAikuVocab(kind, config.getAikuVocab(kind).filterIndexed { i, _ -> i != index })
                    buildRows()
                }
            }
            row.addView(remove, LinearLayout.LayoutParams(dp(48), dp(48)))
            binding.aikuSpaceHolder.addView(row)
        }

        addTextRow(getString(R.string.ai_vocab_add)) { showAddDialog(kind) }
        addTextRow(getString(R.string.ai_vocab_paste)) { showPasteDialog(kind) }
    }

    private fun showAddDialog(kind: String) {
        val input = EditText(this).apply {
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(AikuVocab.MAX_LEN))
            setPadding(dp(20), dp(14), dp(20), dp(14))
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.ai_vocab_add)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                AikuVocab.add(this, kind, input.text.toString())
                buildRows()
            }
            .show()
    }

    private fun showPasteDialog(kind: String) {
        val input = EditText(this).apply {
            minLines = 6
            gravity = Gravity.TOP or Gravity.START
            hint = "PLAY\nLet's go!\nPAUSE\nShh..."
            setPadding(dp(20), dp(14), dp(20), dp(14))
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.ai_vocab_paste)
            .setMessage(R.string.ai_vocab_paste_hint)
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.ai_vocab_import) { _, _ ->
                val added = AikuVocab.import(this, input.text.toString(), kind)
                buildRows()
                android.widget.Toast.makeText(this, getString(R.string.ai_vocab_added, added), android.widget.Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun confirmReset() {
        AlertDialog.Builder(this)
            .setMessage(R.string.ai_vocab_reset_ask)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                config.resetAikuVocab()
                buildRows()
            }
            .show()
    }

    companion object {
        const val EXTRA_PAGE = "aiku_space_page"
        const val PAGE_SPACE = 0
        const val PAGE_VOCAB = 1
        const val PAGE_PLAY_PAUSE = 2
    }
}
