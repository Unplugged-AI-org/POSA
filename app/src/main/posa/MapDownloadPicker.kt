package ai.unplugged.posa

import android.app.Dialog
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.text.format.Formatter
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView

/** The separate city download is represented by a null pack, as in MapAreasActivity. */
internal class MapDownloadPicker(
    private val activity: MapAreasActivity,
    private val onSelect: (StatePack?) -> Unit,
) {
    private var picker: Dialog? = null

    fun show(filter: String = "", first: Int = 0) {
        if (picker?.isShowing == true) return
        val dialog = Dialog(activity, R.style.PosaTheme)
        picker = dialog
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            dialog.window?.setDecorFitsSystemWindows(false)
        }
        dialog.setContentView(R.layout.area_picker)
        activity.insetPicker(dialog.requireViewById(R.id.area_picker))
        val input = dialog.requireViewById<EditText>(R.id.state_query)
        val clear = dialog.requireViewById<View>(R.id.clear_state_query)
        clear.setOnClickListener { input.text.clear() }
        val list = dialog.requireViewById<ListView>(R.id.area_list)
        val areas = AreaAdapter()
        list.adapter = areas
        list.emptyView = dialog.requireViewById(R.id.area_empty)
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                clear.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
                areas.filter(s.toString())
                list.setSelection(0)
            }
        })
        input.setText(filter)
        input.setSelection(input.length())
        list.setSelection(first)
        input.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) false else {
                activity.getSystemService(InputMethodManager::class.java)
                    ?.hideSoftInputFromWindow(input.windowToken, 0)
                true
            }
        }
        list.setOnItemClickListener { _, _, index, _ ->
            dialog.dismiss()
            onSelect(areas.getItem(index))
        }
        dialog.requireViewById<View>(R.id.cancel_picker).setOnClickListener { dialog.dismiss() }
        dialog.setOnDismissListener { if (picker === dialog) picker = null }
        dialog.show()
    }

    fun refresh() {
        val rows = picker?.requireViewById<ListView>(R.id.area_list)?.adapter as? AreaAdapter
        rows?.refreshStatuses()
    }

    fun save(outState: Bundle) {
        picker?.takeIf { it.isShowing }?.let {
            outState.putString("filter", it.requireViewById<EditText>(R.id.state_query).text.toString())
            outState.putInt("first", it.requireViewById<ListView>(R.id.area_list).firstVisiblePosition)
        }
    }

    fun close() {
        picker?.dismiss()
        picker = null
    }

    private inner class AreaAdapter : BaseAdapter() {
        // Put available maps first. Hold the order steady if a download finishes during a tap.
        private val all = (listOf<StatePack?>(null) + StatePackStore.get(activity).packs)
            .sortedBy { it?.name ?: MapPackStore.TITLE }
            .partition { activity.state(it).status == PackStatus.NOT_INSTALLED }
            .let { (available, existing) -> available + existing }
        private var visible = all
        private var statuses = all.map { activity.state(it).status }

        fun refreshStatuses() {
            // Only status changes affect the picker, not individual progress updates.
            if (all.indices.any { statuses[it] != activity.state(all[it]).status }) {
                statuses = all.map { activity.state(it).status }
                notifyDataSetChanged()
            }
        }

        fun filter(term: String) {
            val text = term.trim().replace(".", "").replace(",", "")
            visible = all.filter {
                (it?.name ?: MapPackStore.TITLE).contains(text, ignoreCase = true) ||
                    it?.code.equals(text, ignoreCase = true) ||
                    (it?.code == "DC" && text.equals("Washington DC", ignoreCase = true))
            }.sortedByDescending { it?.code.equals(text, ignoreCase = true) }
            notifyDataSetChanged()
        }

        override fun getCount() = visible.size
        override fun getItem(position: Int) = visible[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: activity.layoutInflater.inflate(R.layout.picker_row, parent, false)
            val pack = getItem(position)
            val progress = activity.state(pack)
            row.findViewById<TextView>(android.R.id.text1).text = pack?.name ?: MapPackStore.TITLE
            row.findViewById<TextView>(android.R.id.text2).text = when (progress.status) {
                PackStatus.NOT_INSTALLED -> Formatter.formatShortFileSize(activity, progress.totalBytes)
                PackStatus.READY -> activity.getString(R.string.area_ready)
                PackStatus.DOWNLOADING -> activity.getString(R.string.area_downloading)
                PackStatus.INTERRUPTED -> activity.getString(R.string.area_interrupted)
            }
            return row
        }
    }
}
