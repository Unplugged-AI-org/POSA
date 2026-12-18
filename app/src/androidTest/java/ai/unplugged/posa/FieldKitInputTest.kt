package ai.unplugged.posa

import android.os.SystemClock
import android.text.InputType
import android.view.View
import android.view.inspector.WindowInspector
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldKitInputTest {
    @Test
    fun tripNameWrapsWithoutChangingKeyboardOrSavingData() {
        ActivityScenario.launchActivityForResult(FieldKitActivity::class.java).use { screen ->
            // The initial database read determines which trip action is visible.
            screen.await { activity ->
                val open = listOf(R.id.kit_new_trip, R.id.kit_rename)
                    .map { activity.findViewById<View>(it) }
                    .firstOrNull { it.isShown } ?: return@await false
                open.performClick()
            }
            lateinit var input: EditText
            screen.await { activity ->
                val field = WindowInspector.getGlobalWindowViews()
                    .flatMap { it.getFocusables(View.FOCUS_FORWARD) }
                    .filterIsInstance<EditText>()
                    .singleOrNull { it.isShown && it.hint == activity.getString(R.string.kit_trip_name) }
                    ?: return@await false
                input = field
                field.isLaidOut
            }
            val name = "Pittsburgh overnight with an extra headlamp and spare batteries ".repeat(2).take(120)
            screen.onActivity {
                assertTrue(input.height >= (48 * input.resources.displayMetrics.density).roundToInt())
                assertEquals(0, input.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE)
                input.setText(name)
                input.setSelection(input.length())
            }
            screen.await { !input.isLayoutRequested && input.layout != null }
            screen.onActivity {
                assertEquals(name, input.text.toString())
                assertTrue("Long trip name should wrap", input.lineCount > 1)
                assertEquals(0, input.scrollX)
                assertTrue(input.layout.height <= input.height - input.compoundPaddingTop - input.compoundPaddingBottom)
            }
        }
    }

    private fun ActivityScenario<FieldKitActivity>.await(ready: (FieldKitActivity) -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        do {
            var done = false
            onActivity { done = ready(it) }
            if (done) return
            SystemClock.sleep(50)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Field Kit editor did not become ready")
    }
}
