package org.fossify.musicplayer.dialogs

import android.app.Activity
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.musicplayer.R
import org.fossify.musicplayer.models.Track

/** Lists the songs in the app's own library, with a search box. Tapping one picks it. */
class AutomixTrackPickerDialog(
    private val activity: Activity,
    tracks: List<Track>,
    private val onPick: (Track) -> Unit,
) {
    private var dialog: AlertDialog? = null
    private val sorted = tracks.sortedBy { it.title.lowercase() }

    init {
        val textColor = activity.getProperTextColor()
        val density = activity.resources.displayMetrics.density

        val trackAdapter = object : ArrayAdapter<Track>(activity, android.R.layout.simple_list_item_1, ArrayList(sorted)) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                val track = getItem(position)
                view.text = if (track == null) "" else "${track.title} \u2013 ${track.artist}"
                view.setTextColor(textColor)
                view.textSize = 15f
                return view
            }
        }

        val search = EditText(activity).apply {
            setHint(R.string.automix_test_search)
            setSingleLine()
            setTextColor(textColor)
            setHintTextColor((textColor and 0x00FFFFFF) or 0x80000000.toInt())
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val query = s?.toString().orEmpty().trim().lowercase()
                    trackAdapter.clear()
                    trackAdapter.addAll(
                        if (query.isEmpty()) sorted
                        else sorted.filter { "${it.title} ${it.artist}".lowercase().contains(query) }
                    )
                }
            })
        }

        val list = ListView(activity).apply {
            adapter = trackAdapter
            setOnItemClickListener { _, _, position, _ ->
                val track = trackAdapter.getItem(position) ?: return@setOnItemClickListener
                dialog?.dismiss()
                onPick(track)
            }
        }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * density).toInt()
            setPadding(pad, (8 * density).toInt(), pad, 0)
            addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (380 * density).toInt()))
        }

        activity.getAlertDialogBuilder().apply {
            activity.setupDialogStuff(root, this, R.string.automix_test_pick_title) { alertDialog ->
                dialog = alertDialog
            }
        }
    }
}
