package ai.unplugged.posa

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

class MapAreasActivity : PosaActivity() {
    private val city by lazy { MapPackStore.get(this) }
    private val states by lazy { StatePackStore.get(this) }
    // Downtown Pittsburgh has a separate two-file store and no state code.
    private val areas by lazy { (states.packs + listOf(null)).sortedBy { name(it) } }
    private val picker = MapDownloadPicker(this, ::showDetails)
    private lateinit var search: MapAreaSearch
    private var stopCity: (() -> Unit)? = null
    private var stopStates: (() -> Unit)? = null
    private var installed: List<StatePack?>? = null
    private val transferRows = mutableMapOf<StatePack?, View>()
    private var details: AlertDialog? = null
    private var detailPack: StatePack? = null
    private var confirmation: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.map_areas)
        applyInsets(findViewById(R.id.page))
        search = MapAreaSearch(this, savedInstanceState, ::openPlace, ::openAll)
        findViewById<View>(R.id.back).setOnClickListener { finish() }
        findViewById<View>(R.id.choose_area).setOnClickListener { picker.show() }
        findViewById<View>(R.id.first_download).setOnClickListener { picker.show() }
        findViewById<View>(R.id.open_all_maps).setOnClickListener { openAll() }
        refresh()
        savedInstanceState?.getString("filter")?.let { picker.show(it, savedInstanceState.getInt("first")) }
        savedInstanceState?.getString("details")?.let { showDetails(states.pack(it)) }
    }

    internal fun insetPicker(view: View) = applyInsets(view)

    private fun name(pack: StatePack?) = pack?.name ?: MapPackStore.TITLE

    internal fun state(pack: StatePack?) = if (pack == null) city.state else states.state(pack.code)

    private fun installedBytes(pack: StatePack?) =
        if (pack == null) city.state.totalBytes else states.installedBytes(pack.code)

    private fun size(bytes: Long) = Formatter.formatShortFileSize(this, bytes)

    override fun onStart() {
        super.onStart()
        stopCity = city.observe { refresh() }
        stopStates = states.observe(::refresh)
        search.start()
    }

    override fun onStop() {
        search.stop()
        stopCity?.invoke()
        stopCity = null
        stopStates?.invoke()
        stopStates = null
        super.onStop()
    }

    private fun refresh() {
        val ready = mutableListOf<StatePack?>()
        val transfers = findViewById<LinearLayout>(R.id.map_transfers)
        for (pack in areas) {
            val current = state(pack)
            when (current.status) {
                PackStatus.DOWNLOADING, PackStatus.INTERRUPTED -> {
                    val row = transferRows.getOrPut(pack) {
                        layoutInflater.inflate(R.layout.map_transfer, transfers, false).also {
                            it.findViewById<TextView>(R.id.transfer_title).text = name(pack)
                            it.findViewById<View>(R.id.transfer_details).apply {
                                contentDescription = getString(R.string.manage_transfer, name(pack))
                                setOnClickListener { showDetails(pack) }
                            }
                            transfers.addView(it)
                        }
                    }
                    if (row.tag != current) renderTransfer(row, pack, current)
                }
                else -> {
                    transferRows.remove(pack)?.let(transfers::removeView)
                    if (current.status == PackStatus.READY) ready.add(pack)
                }
            }
        }
        val first = ready.isEmpty() && transferRows.isEmpty()
        findViewById<View>(R.id.empty_maps).visible(first)
        findViewById<View>(R.id.first_download).visible(first)
        findViewById<View>(R.id.choose_area).visible(!first)
        // Keep keyboard focus and search results intact during progress updates.
        if (installed != ready) {
            installed = ready
            renderLibrary(ready)
        }
        details?.let { renderDetails(it, detailPack) }
        picker.refresh()
    }

    private fun renderLibrary(ready: List<StatePack?>) {
        findViewById<View>(R.id.open_all_maps).visible(ready.isNotEmpty())
        findViewById<View>(R.id.downloaded_section).visible(ready.isNotEmpty())
        findViewById<TextView>(R.id.download_count).text = getString(R.string.downloaded_count, ready.size)
        findViewById<TextView>(R.id.storage_total).text =
            getString(R.string.used_space, size(ready.sumOf(::installedBytes)))
        val list = findViewById<LinearLayout>(R.id.downloaded_list)
        list.removeAllViews()
        for (pack in ready) {
            val button = layoutInflater.inflate(R.layout.downloaded_map, list, false) as Button
            button.text = name(pack)
            button.setOnClickListener { showDetails(pack) }
            list.addView(button)
        }
        // Prefer the state label when an identical place appears in both city and state indexes.
        search.setAreas(buildList {
            ready.filterNotNull().forEach { add(MapPoiArea(it.code, states.poiFile(it.code))) }
            if (null in ready) add(MapPoiArea(null, city.poiFile))
        })
    }

    private fun showDetails(pack: StatePack?) {
        val content = layoutInflater.inflate(R.layout.map_details, null)
        val dialog = AlertDialog.Builder(this).setView(content).create()
        detailPack = pack
        details = dialog
        content.findViewById<TextView>(R.id.pack_title).text = name(pack)
        content.findViewById<TextView>(R.id.pack_version).text =
            getString(R.string.pack_version, pack?.version ?: MapPackStore.VERSION)
        content.findViewById<View>(R.id.close_details).setOnClickListener { dialog.dismiss() }
        content.findViewById<View>(R.id.remove_area).setOnClickListener {
            dialog.dismiss()
            confirmRemoval(pack)
        }
        dialog.setOnDismissListener { if (details === dialog) details = null }
        dialog.show()
        renderDetails(dialog, pack)
    }

    private fun renderDetails(dialog: AlertDialog, pack: StatePack?) {
        val current = state(pack)
        val ready = current.status == PackStatus.READY
        dialog.requireViewById<TextView>(R.id.pack_size).text = if (ready)
            getString(R.string.used_space, size(installedBytes(pack)))
        else getString(R.string.download_size, size(current.totalBytes))
        dialog.requireViewById<View>(R.id.remove_area).visible(ready || current.status == PackStatus.INTERRUPTED)
        dialog.requireViewById<Button>(R.id.pack_action).apply {
            setText(actionLabel(current.status))
            setOnClickListener {
                dialog.dismiss()
                act(pack, current.status)
            }
        }
    }

    private fun confirmRemoval(pack: StatePack?) {
        confirmation = AlertDialog.Builder(this)
            .setTitle(getString(R.string.remove_area_title, name(pack)))
            .setMessage(R.string.remove_area_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.remove_area_confirm) { _, _ ->
                if (pack == null) city.remove() else states.remove(pack.code)
                refresh()
            }.show()
    }

    private fun actionLabel(status: PackStatus) = when (status) {
        PackStatus.READY -> R.string.open_pack_map
        PackStatus.DOWNLOADING -> R.string.pause_download
        PackStatus.INTERRUPTED -> R.string.retry_download
        PackStatus.NOT_INSTALLED -> R.string.download_area
    }

    private fun act(pack: StatePack?, expected: PackStatus) {
        if (state(pack).status != expected) return
        when (expected) {
            PackStatus.READY -> openMap(pack)
            PackStatus.DOWNLOADING -> if (pack == null) city.cancel() else states.cancel(pack.code)
            PackStatus.NOT_INSTALLED, PackStatus.INTERRUPTED -> {
                if (pack == null) city.download() else states.download(pack.code)
                findViewById<View>(R.id.page).scrollTo(0, 0)
            }
        }
    }

    private fun renderTransfer(row: View, pack: StatePack?, current: PackState) {
        row.tag = current
        val downloading = current.status == PackStatus.DOWNLOADING
        val verifying = current.downloadedBytes >= current.totalBytes
        row.findViewById<Button>(R.id.transfer_action).apply {
            setText(actionLabel(current.status))
            setOnClickListener { act(pack, current.status) }
        }
        row.findViewById<ProgressBar>(R.id.pack_progress).apply {
            visible(downloading)
            isIndeterminate = downloading && (verifying || current.message != null)
            progress = (current.downloadedBytes * 100 / current.totalBytes.coerceAtLeast(1)).toInt()
        }
        row.findViewById<TextView>(R.id.pack_status).apply {
            accessibilityLiveRegion = if (downloading && !verifying) View.ACCESSIBILITY_LIVE_REGION_NONE
                else View.ACCESSIBILITY_LIVE_REGION_POLITE
            text = current.message ?: when {
                !downloading -> getString(R.string.pack_interrupted)
                verifying -> getString(R.string.pack_verifying)
                else -> getString(R.string.pack_downloading, size(current.downloadedBytes), size(current.totalBytes))
            }
        }
    }

    private fun View.visible(show: Boolean) {
        visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun openAll() {
        startActivityForResult(Intent(this, MapActivity::class.java)
            .putExtra(MapActivity.EXTRA_DOWNLOADED, true)
            .putExtra(MapActivity.EXTRA_ALL_AREAS, true), SELECT_PLACE)
    }

    private fun openPlace(place: MapPoiResult) {
        val pack = if (place.areaCode == null) null else states.pack(place.areaCode) ?: return
        openMap(pack, place)
    }

    private fun openMap(pack: StatePack?, place: MapPoiResult? = null) {
        if (state(pack).status != PackStatus.READY) return
        val mapIntent = Intent(this, MapActivity::class.java)
            .putExtra(MapActivity.EXTRA_DOWNLOADED, true)
            .putExtra(MapActivity.EXTRA_STATE_CODE, pack?.code)
        if (place != null) {
            mapIntent.putExtra(MapActivity.EXTRA_PLACE_NAME, place.name)
            mapIntent.putExtra(MapActivity.EXTRA_LATITUDE, place.latitude)
            mapIntent.putExtra(MapActivity.EXTRA_LONGITUDE, place.longitude)
        }
        startActivityForResult(mapIntent, SELECT_PLACE)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != SELECT_PLACE || data == null) return
        when (resultCode) {
            MapActivity.RESULT_CENTER -> search.useCenter(data)
            RESULT_OK -> {
                setResult(RESULT_OK, data)
                finish()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        search.save(outState)
        picker.save(outState)
        if (details?.isShowing == true) outState.putString("details", detailPack?.code.orEmpty())
    }

    override fun onDestroy() {
        picker.close()
        details?.dismiss()
        confirmation?.dismiss()
        search.close()
        super.onDestroy()
    }

    private companion object {
        const val SELECT_PLACE = 1
    }
}
