package ai.unplugged.posa

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstUseTest {
    @Test
    fun questionStaysVisibleAndAcceptsTypingAboveAnExpandedSource() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { it.findViewById<Button>(R.id.open_ask)?.performClick() }
            instrumentation.waitForIdleSync()
            screen.onActivity {
                it.findViewById<Button>(R.id.example).performClick()
                it.findViewById<Button>(R.id.answer).performClick()
                it.findViewById<Button>(R.id.toggle_sources).performClick()
            }
            instrumentation.waitForIdleSync()
            screen.onActivity {
                val field = it.findViewById<EditText>(R.id.question)
                it.findViewById<ListView>(android.R.id.list).setSelectionFromTop(0, -field.top)
            }
            instrumentation.waitForIdleSync()
            val box = Rect()
            screen.onActivity { activity ->
                val field = activity.findViewById<EditText>(R.id.question)
                assertTrue(field.getGlobalVisibleRect(box))
            }
            val down = SystemClock.uptimeMillis()
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(
                    down, SystemClock.uptimeMillis(), action, box.exactCenterX(), box.exactCenterY(), 0
                )
                instrumentation.sendPointerSync(event)
                event.recycle()
            }
            // Wait for the input method and the subsequent ListView layout pass.
            val deadline = down + 10_000
            var resized = false
            while (!resized && SystemClock.uptimeMillis() < deadline) {
                screen.onActivity {
                    val list = it.findViewById<ListView>(android.R.id.list)
                    resized = list.rootWindowInsets.isVisible(WindowInsets.Type.ime()) &&
                        it.findViewById<View>(R.id.ask_shortcuts).visibility == View.GONE
                }
                if (!resized) SystemClock.sleep(50)
            }
            assertTrue("Enable the on-screen keyboard", resized)
            instrumentation.waitForIdleSync()
            var touchMode = false
            screen.onActivity {
                val field = it.findViewById<EditText>(R.id.question)
                assertTrue("Question lost focus on resize", field.hasFocus())
                assertTrue("Question scrolled behind the keyboard", field.getGlobalVisibleRect(box))
                touchMode = field.isInTouchMode
                field.selectAll()
            }
            val query = "how should i store a sleeping bag"
            try {
                instrumentation.sendStringSync(query)
                screen.onActivity { assertEquals(query, it.findViewById<EditText>(R.id.question).text.toString()) }
            } finally {
                // sendStringSync injects hardware keys. Keep subsequent touch tests in their original mode.
                instrumentation.setInTouchMode(touchMode)
            }
        }
    }

    @Test
    fun shortcutsStayBelowResultsWhenReadingSources() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            fun shortcutBounds(): List<Rect> {
                instrumentation.waitForIdleSync()
                val bounds = mutableListOf<Rect>()
                screen.onActivity { activity ->
                    val list = Rect()
                    assertTrue(activity.findViewById<ListView>(android.R.id.list).getGlobalVisibleRect(list))
                    for (id in listOf(R.id.open_field_kit, R.id.open_map, R.id.find_on_map)) {
                        val button = activity.findViewById<Button>(id)
                        val rect = Rect()
                        assertTrue(button.isEnabled && button.isClickable && button.getGlobalVisibleRect(rect))
                        assertEquals(button.height, rect.height())
                        assertTrue("Shortcut overlaps results", rect.top >= list.bottom)
                        bounds.add(rect)
                    }
                }
                return bounds
            }
            screen.onActivity { it.findViewById<Button>(R.id.open_ask)?.performClick() }
            val initial = shortcutBounds()
            screen.onActivity {
                it.findViewById<Button>(R.id.example).performClick()
                it.findViewById<Button>(R.id.answer).performClick()
                it.findViewById<Button>(R.id.toggle_sources).performClick()
            }
            assertEquals(initial, shortcutBounds())
            screen.recreate()
            assertEquals(initial, shortcutBounds())
            screen.onActivity { assertTrue(it.findViewById<View>(R.id.source).isShown) }
        }
    }

    @Test
    fun emergencyQuestionFitsBeforeOpeningReviewedSource() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.onActivity { it.findViewById<Button>(R.id.open_ask)?.performClick() }
            instrumentation.waitForIdleSync()
            screen.onActivity { it.findViewById<Button>(R.id.example).performClick() }
            instrumentation.waitForIdleSync()
            screen.onActivity { activity ->
                val field = activity.findViewById<EditText>(R.id.question)
                assertEquals("What basic items belong in an emergency supply kit?", field.text.toString())
                val layout = field.layout
                val width = field.width - field.compoundPaddingLeft - field.compoundPaddingRight
                val height = field.height - field.compoundPaddingTop - field.compoundPaddingBottom
                assertEquals("Opening words scrolled off screen", 0, field.scrollX)
                assertEquals(0, field.scrollY)
                assertTrue("Question exceeds the field height", layout.height <= height)
                for (line in 0 until layout.lineCount) {
                    assertTrue("Question extends past the field", layout.getLineWidth(line) <= width)
                    assertEquals(0, layout.getEllipsisCount(line))
                }
                val editor = EditorInfo()
                field.onCreateInputConnection(editor)
                assertEquals(EditorInfo.IME_ACTION_SEARCH, editor.imeOptions and EditorInfo.IME_MASK_ACTION)
                assertEquals(0, editor.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION)

                val answer = activity.findViewById<Button>(R.id.answer)
                assertEquals("Answer", answer.text.toString())
                // Filling the example must leave the question identified and Answer next in reading order.
                assertEquals(activity.getString(R.string.question_hint),
                    field.createAccessibilityNodeInfo().hintText?.toString())
                val controls = arrayListOf<View>()
                activity.findViewById<ListView>(android.R.id.list).addChildrenForAccessibility(controls)
                val exampleIndex = controls.indexOf(activity.findViewById(R.id.example))
                assertTrue(exampleIndex >= 0)
                assertEquals(answer, controls.getOrNull(exampleIndex + 1))
                answer.performClick()
                assertEquals("Reviewed", activity.findViewById<TextView>(R.id.status).text.toString())
                activity.findViewById<Button>(R.id.toggle_sources).performClick()
                val source = activity.findViewById<TextView>(R.id.source_title)
                assertTrue(source.isShown)
                assertEquals("Build A Kit", source.text.toString())
            }
        }
    }
}
