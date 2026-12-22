package ai.unplugged.posa

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ChecklistRenameTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun renameOnReturnPreservesAnswer() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("checklistRename").toBoolean())
        require(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("field-kit", Context.MODE_PRIVATE)
        FieldKitStore(context).use { store ->
            require(store.trips().isEmpty() && !prefs.contains("last_trip")) { "Use an empty emulator" }
            val other = store.createTrip("Lake Walk")
            val trip = store.createTrip("Pine Loop")
            try {
                ActivityScenario.launch(MainActivity::class.java).use { screen ->
                    screen.onActivity { it.findViewById<View>(R.id.open_ask)?.performClick() }
                    click(R.id.open_field_kit)
                    click(R.id.kit_attach)
                    awaitText(R.id.context_label, "Checklist · Pine Loop")
                    click(R.id.example)
                    click(R.id.answer)
                    click(R.id.toggle_sources)
                    click(R.id.return_to_context)
                    click(R.id.kit_rename)
                    await("Rename dialog") { root ->
                        val input = root.getFocusables(View.FOCUS_FORWARD).filterIsInstance<EditText>()
                            .singleOrNull { it.text.toString() == "Pine Loop" } ?: return@await false
                        input.setText("Pine Ridge")
                        root.findViewById<View>(android.R.id.button1).performClick()
                    }
                    awaitText(R.id.kit_trip_name, "Pine Ridge")
                    instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                    awaitText(R.id.context_label, "Checklist · Pine Ridge")

                    // Changing the most recent trip must not retarget the attachment.
                    click(R.id.open_field_kit)
                    click(R.id.kit_trips)
                    await("Lake Walk in Trips") { root ->
                        val rows = arrayListOf<View>()
                        root.findViewsWithText(rows, "Lake Walk", View.FIND_VIEWS_WITH_TEXT)
                        val row = rows.singleOrNull() ?: return@await false
                        val list = row.parent as? ListView ?: return@await false
                        val index = list.getPositionForView(row)
                        list.performItemClick(row, index, list.getItemIdAtPosition(index))
                    }
                    awaitText(R.id.kit_trip_name, "Lake Walk")
                    click(R.id.back)
                    awaitText(R.id.context_label, "Checklist · Pine Ridge")
                    click(R.id.return_to_context)
                    awaitText(R.id.kit_trip_name, "Pine Ridge")
                    click(R.id.back)
                    awaitText(R.id.context_label, "Checklist · Pine Ridge")
                    screen.onActivity {
                        assertEquals("What basic items belong in an emergency supply kit?",
                            it.findViewById<TextView>(R.id.question).text.toString())
                        assertTrue(it.findViewById<View>(R.id.reviewed_card).isShown)
                        assertTrue(it.findViewById<View>(R.id.source).isShown)
                    }

                    // A normal visit to Field Kit must not reattach a removed checklist.
                    click(R.id.remove_context)
                    click(R.id.open_field_kit)
                    awaitText(R.id.kit_trip_name, "Pine Ridge")
                    click(R.id.back)
                    await("Ask") { it.findViewById<View>(R.id.question)?.isShown == true }
                    screen.onActivity { assertFalse(it.findViewById<View>(R.id.attachment).isShown) }
                }
            } finally {
                store.writableDatabase.delete("trips", "id IN (?, ?)", arrayOf(trip.toString(), other.toString()))
                prefs.edit().remove("last_trip").apply()
            }
        }
    }

    private fun click(id: Int) = await(instrumentation.targetContext.resources.getResourceEntryName(id)) {
        val button = it.findViewById<View>(id)
        button != null && button.isShown && button.isEnabled && button.performClick()
    }

    private fun awaitText(id: Int, expected: String) = await(expected) {
        val label = it.findViewById<TextView>(id)
        label != null && label.isShown && label.text.toString() == expected
    }

    // Wait for the foreground activity or dialog and for asynchronous Field Kit reads and writes.
    private fun await(description: String, ready: (View) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        do {
            var done = false
            instrumentation.runOnMainSync {
                val root = WindowInspector.getGlobalWindowViews().firstOrNull { it.hasWindowFocus() }
                done = root != null && ready(root)
            }
            if (done) return
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Timed out waiting for $description")
    }
}
