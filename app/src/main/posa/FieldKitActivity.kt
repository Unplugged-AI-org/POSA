package ai.unplugged.posa

import android.app.AlertDialog
import android.content.Intent
import android.database.SQLException
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class FieldKitActivity : PosaActivity() {
    private data class Checklist(
        val trips: List<KitTrip>,
        val trip: KitTrip?,
        val tasks: List<KitTask>,
        val gear: List<KitGear>,
        val links: Map<Long, Set<Long>>,
        val counts: KitCounts,
    )

    private enum class Editor { NEW_TRIP, RENAME_TRIP, TASK, GEAR, NOTE }

    private val preferences by lazy { getSharedPreferences("field-kit", MODE_PRIVATE) }
    private lateinit var checklist: Checklist
    private var initialTripId = 0L
    private var updatingForm = false
    private var pendingTaskToggles = 0
    private val busy get() = updatingForm || pendingTaskToggles > 0
    private val taskChecks = mutableMapOf<Long, CheckBox>()
    private var activeDialog: AlertDialog? = null
    private var editorState: (() -> Bundle)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.field_kit)
        applyInsets(findViewById(R.id.page))
        findViewById<Button>(R.id.back).setOnClickListener { finish() }
        findViewById<Button>(R.id.kit_trips).setOnClickListener { chooseTrip() }
        findViewById<Button>(R.id.kit_new_trip).setOnClickListener { edit(Editor.NEW_TRIP) }
        findViewById<Button>(R.id.kit_rename).setOnClickListener { edit(Editor.RENAME_TRIP) }
        findViewById<Button>(R.id.kit_attach).setOnClickListener { attachChecklist() }
        findViewById<Button>(R.id.kit_add_task).setOnClickListener { edit(Editor.TASK) }
        findViewById<Button>(R.id.kit_add_gear).setOnClickListener { edit(Editor.GEAR) }
        findViewById<Button>(R.id.kit_edit_note).setOnClickListener { edit(Editor.NOTE) }
        initialTripId = savedInstanceState?.getLong("selected_trip")
            ?: intent.getLongExtra(AskHandoff.EXTRA_TRIP_ID, 0L)
        update(exactTripId = initialTripId.takeIf { it > 0L }, after = {
            savedInstanceState?.getBundle("editor")?.let { draft ->
                if (draft.getLong("trip") == (checklist.trip?.id ?: 0L)) {
                    val kind = Editor.valueOf(requireNotNull(draft.getString("kind")))
                    val task = checklist.tasks.find { it.id == draft.getLong("task") }
                    edit(kind, task, draft)
                }
            }
        })
    }

    private fun attachChecklist() {
        if (busy) return
        val trip = checklist.trip ?: return
        val attachment = Intent()
            .putExtra(AskHandoff.EXTRA_TRIP_ID, trip.id)
            .putExtra(AskHandoff.EXTRA_TRIP_NAME, trip.name)
        setResult(RESULT_OK, attachment)
        finish()
    }

    // Serialize database work across activity recreation so the next read sees any pending save.
    private fun update(
        taskToggle: Boolean = false,
        exactTripId: Long? = null,
        after: () -> Unit = {},
        operation: FieldKitStore.() -> Long? = { null },
    ) {
        if (updatingForm || (!taskToggle && pendingTaskToggles > 0)) return
        if (taskToggle) pendingTaskToggles++ else updatingForm = true
        databaseWorker.execute {
            val result = try {
                FieldKitStore(applicationContext).use { store ->
                    val selected = store.operation()
                    val trips = store.trips()
                    val trip = if (exactTripId != null) {
                        trips.find { it.id == exactTripId }
                    } else {
                        val recent = selected ?: preferences.getLong("last_trip", 0L)
                        trips.find { it.id == recent } ?: trips.firstOrNull()
                    }
                    val id = trip?.id
                    if (id != null) preferences.edit().putLong("last_trip", id).apply()
                    Checklist(
                        trips, trip,
                        id?.let(store::tasks).orEmpty(), id?.let(store::gear).orEmpty(),
                        id?.let(store::links).orEmpty(), id?.let(store::counts) ?: KitCounts(0, 0),
                    )
                }
            } catch (error: SQLException) {
                Log.e("POSA", "Field Kit database operation failed", error)
                null
            }
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (taskToggle) pendingTaskToggles-- else updatingForm = false
                if (result == null) {
                    val message = if (::checklist.isInitialized) R.string.kit_save_failed else R.string.kit_read_failed
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                } else {
                    if (exactTripId != null && result.trip == null) {
                        Toast.makeText(this, R.string.kit_trip_unavailable, Toast.LENGTH_LONG).show()
                        finish()
                        return@runOnUiThread
                    }
                    checklist = result
                }
                if (pendingTaskToggles > 0 || !::checklist.isInitialized) return@runOnUiThread
                if (taskToggle) renderTaskStatus() else render()
                if (result != null) after()
            }
        }
    }

    private fun render() {
        val trip = checklist.trip
        findViewById<View>(R.id.kit_trips).visibility = if (trip == null) View.GONE else View.VISIBLE
        findViewById<View>(R.id.kit_empty).visibility = if (trip == null) View.VISIBLE else View.GONE
        findViewById<View>(R.id.kit_trip).visibility = if (trip == null) View.GONE else View.VISIBLE
        if (trip == null) return
        findViewById<TextView>(R.id.kit_trip_name).text = trip.name
        val tasks = findViewById<LinearLayout>(R.id.kit_tasks)
        taskChecks.clear()
        tasks.removeAllViews()
        if (checklist.tasks.isEmpty()) tasks.addView(label(getString(R.string.kit_no_tasks)))
        for (task in checklist.tasks) addTaskRow(tasks, task)
        renderTaskStatus()

        val gear = findViewById<LinearLayout>(R.id.kit_gear_list)
        gear.removeAllViews()
        if (checklist.gear.isEmpty()) gear.addView(label(getString(R.string.kit_no_gear)))
        for (item in checklist.gear) {
            val state = getString(if (item.missing) R.string.kit_missing else R.string.kit_available)
            gear.addView(action(getString(R.string.kit_gear_state, item.name, state)) {
                chooseAvailability(trip.id, item)
            }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL })
        }
        findViewById<TextView>(R.id.kit_note).text = trip.note.ifBlank { getString(R.string.kit_empty_note) }
        findViewById<Button>(R.id.kit_edit_note).setText(
            if (trip.note.isBlank()) R.string.kit_add_note else R.string.kit_edit_note,
        )
    }

    // Refresh in place so a database callback between finger-down and finger-up preserves the tap.
    private fun renderTaskStatus() {
        val counts = checklist.counts
        findViewById<TextView>(R.id.kit_counts).text = getString(
            R.string.kit_counts,
            resources.getQuantityString(R.plurals.kit_unfinished, counts.unfinishedTasks, counts.unfinishedTasks),
            resources.getQuantityString(R.plurals.kit_missing_items, counts.missingGear, counts.missingGear),
        )
        for (task in checklist.tasks) taskChecks[task.id]?.isChecked = task.complete
    }

    private fun addTaskRow(list: LinearLayout, task: KitTask) {
        val tripId = requireNotNull(checklist.trip).id
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val check = CheckBox(this).apply {
            text = task.name
            textSize = 16f
            minHeight = dp(48)
            setOnClickListener {
                if (updatingForm || !isAttachedToWindow) {
                    isChecked = !isChecked
                    return@setOnClickListener
                }
                val complete = isChecked
                update(taskToggle = true) {
                    setTaskComplete(task.id, complete)
                    tripId
                }
            }
        }
        taskChecks[task.id] = check
        row.addView(check, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(action(getString(R.string.kit_edit)) { edit(Editor.TASK, task) }.apply {
            contentDescription = getString(R.string.kit_edit_named, task.name)
        })
        list.addView(row)
        val ids = checklist.links[task.id].orEmpty()
        if (ids.isNotEmpty()) {
            val linked = checklist.gear.filter { it.id in ids }.joinToString { it.name }
            list.addView(label(getString(R.string.kit_uses, linked)).apply {
                setPaddingRelative(dp(32), 0, 0, dp(4))
            })
        }
    }

    private fun chooseTrip() {
        if (busy) return
        val trips = checklist.trips
        AlertDialog.Builder(this).setTitle(R.string.kit_trips)
            .setItems(trips.map { it.name }.toTypedArray()) { _, i ->
                update(after = { findViewById<ScrollView>(R.id.page).scrollTo(0, 0) }) { trips[i].id }
            }
            .setPositiveButton(R.string.kit_new_trip) { _, _ -> edit(Editor.NEW_TRIP) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun chooseAvailability(tripId: Long, item: KitGear) {
        if (busy) return
        val options = arrayOf(getString(R.string.kit_missing), getString(R.string.kit_available))
        AlertDialog.Builder(this).setTitle(item.name)
            .setSingleChoiceItems(options, if (item.missing) 0 else 1) { dialog, index ->
                dialog.dismiss()
                update {
                    setGearMissing(item.id, index == 0)
                    tripId
                }
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun edit(kind: Editor, task: KitTask? = null, draft: Bundle? = null) {
        if (busy) return
        val trip = checklist.trip
        val title = when (kind) {
            Editor.NEW_TRIP -> R.string.kit_new_trip
            Editor.RENAME_TRIP -> R.string.kit_rename_trip
            Editor.TASK -> if (task == null) R.string.kit_add_task else R.string.kit_edit_task
            Editor.GEAR -> R.string.kit_add_gear
            Editor.NOTE -> R.string.kit_field_note
        }
        val hint = when (kind) {
            Editor.NEW_TRIP, Editor.RENAME_TRIP -> R.string.kit_trip_name
            Editor.TASK -> R.string.kit_task_name
            Editor.GEAR -> R.string.kit_gear_name
            Editor.NOTE -> R.string.kit_field_note
        }
        val original = when (kind) {
            Editor.RENAME_TRIP -> trip?.name
            Editor.TASK -> task?.name
            Editor.NOTE -> trip?.note
            else -> null
        }
        val note = kind == Editor.NOTE
        val input = EditText(this).apply {
            setHint(hint)
            setSingleLine(!note)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                (if (note) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
            // Keep the keyboard's single-line action for names. Let the dialog scroll long drafts.
            if (!note) {
                setHorizontallyScrolling(false)
                maxLines = Int.MAX_VALUE
            }
            minimumHeight = dp(48)
            minLines = if (note) 3 else 1
            gravity = Gravity.TOP or Gravity.START
            filters = arrayOf(InputFilter.LengthFilter(if (note) 2000 else 120))
            setText(draft?.getString("text") ?: original.orEmpty())
            setSelection(length())
        }
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), 0)
            addView(input)
        }
        val selected = draft?.getLongArray("links")?.toMutableSet()
            ?: checklist.links[task?.id].orEmpty().toMutableSet()
        if (kind == Editor.TASK) {
            fields.addView(label(getString(R.string.kit_linked_gear)).apply { setPadding(0, dp(12), 0, 0) })
            if (checklist.gear.isEmpty()) fields.addView(label(getString(R.string.kit_link_hint)))
            for (item in checklist.gear) {
                fields.addView(CheckBox(this).apply {
                    text = item.name
                    minHeight = dp(48)
                    isChecked = item.id in selected
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selected.add(item.id) else selected.remove(item.id)
                    }
                })
            }
        }
        val missing = CheckBox(this).apply {
            setText(R.string.kit_gear_missing)
            minHeight = dp(48)
            isChecked = draft?.getBoolean("missing") == true
        }
        if (kind == Editor.GEAR) fields.addView(missing)
        val dialog = AlertDialog.Builder(this).setTitle(title)
            .setView(ScrollView(this).apply { addView(fields) })
            .setPositiveButton(R.string.kit_save, null)
            .setNegativeButton(android.R.string.cancel, null).create()
        activeDialog = dialog
        editorState = {
            Bundle().apply {
                putString("kind", kind.name)
                putLong("trip", trip?.id ?: 0L)
                putLong("task", task?.id ?: 0L)
                putString("text", input.text.toString())
                putBoolean("missing", missing.isChecked)
                putLongArray("links", selected.toLongArray())
            }
        }
        dialog.setOnDismissListener {
            editorState = null
            activeDialog = null
        }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val value = input.text.toString().trim()
            if (value.isEmpty() && !note) {
                input.error = getString(R.string.kit_name_required)
                return@setOnClickListener
            }
            if (kind == Editor.GEAR && checklist.gear.any { it.name.equals(value, ignoreCase = true) }) {
                input.error = getString(R.string.kit_duplicate_gear)
                return@setOnClickListener
            }
            val linked = selected.toSet()
            val isMissing = missing.isChecked
            update(after = { dialog.dismiss() }) {
                when (kind) {
                    Editor.NEW_TRIP -> return@update createTrip(value)
                    Editor.RENAME_TRIP -> renameTrip(requireNotNull(trip).id, value)
                    Editor.TASK -> saveTask(requireNotNull(trip).id, task?.id, value, linked)
                    Editor.GEAR -> addGear(requireNotNull(trip).id, value, isMissing)
                    Editor.NOTE -> saveNote(requireNotNull(trip).id, value)
                }
                trip.id
            }
        }
    }

    private fun label(value: String) = TextView(this).apply {
        text = value
        textSize = 16f
    }

    private fun action(value: String, onClick: () -> Unit) =
        Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = value
            isAllCaps = false
            minHeight = dp(48)
            setTextColor(getColor(R.color.forest))
            setOnClickListener { onClick() }
        }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).roundToInt()

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (!::checklist.isInitialized) {
            outState.putLong("selected_trip", initialTripId)
        } else if (!busy) {
            checklist.trip?.let { outState.putLong("selected_trip", it.id) }
        }
        if (!busy) editorState?.invoke()?.let { outState.putBundle("editor", it) }
    }

    override fun onDestroy() {
        activeDialog?.dismiss()
        super.onDestroy()
    }

    private companion object {
        val databaseWorker = Executors.newSingleThreadExecutor()
    }
}
