package ai.unplugged.posa

import android.graphics.Rect
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceAccessibilityTest {
    @Test
    fun reviewedSourceKeepsItsToggleVisibleAndDescribesItsState() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            fun step(action: (MainActivity) -> Unit) {
                screen.onActivity { action(it) }
                instrumentation.waitForIdleSync()
            }

            step { it.findViewById<Button>(R.id.open_ask)?.performClick() }
            step { it.findViewById<Button>(R.id.example).performClick() }
            step { it.findViewById<Button>(R.id.answer).performClick() }
            step { activity ->
                val toggle = activity.findViewById<Button>(R.id.toggle_sources)
                assertEquals("Show sources (1)", toggle.text.toString())
                assertEquals("Collapsed", toggle.createAccessibilityNodeInfo().stateDescription)
                toggle.performClick()
            }
            fun checkOpen(activity: MainActivity) {
                val toggle = activity.findViewById<Button>(R.id.toggle_sources)
                assertEquals("Hide sources", toggle.text.toString())
                assertEquals("Expanded", toggle.createAccessibilityNodeInfo().stateDescription)
                val list = activity.findViewById<ListView>(android.R.id.list)
                val bounds = Rect()
                toggle.getDrawingRect(bounds)
                list.offsetDescendantRectToMyCoords(toggle, bounds)
                assertTrue("Clipped toggle: $bounds, top inset ${list.paddingTop}",
                    bounds.top >= list.paddingTop && bounds.bottom <= list.height - list.paddingBottom)
                val title = activity.findViewById<TextView>(R.id.source_title)
                assertTrue(title.isShown && title.isAccessibilityHeading)
                assertEquals("Build A Kit", title.text.toString())
            }
            step(::checkOpen)
            screen.recreate()
            instrumentation.waitForIdleSync()
            step(::checkOpen)
            step { it.findViewById<Button>(R.id.toggle_sources).performClick() }
            step { activity ->
                assertFalse(activity.findViewById<View>(R.id.source).isShown)
                val toggle = activity.findViewById<Button>(R.id.toggle_sources)
                assertEquals("Show sources (1)", toggle.text.toString())
                assertEquals("Collapsed", toggle.createAccessibilityNodeInfo().stateDescription)
                val question = activity.findViewById<EditText>(R.id.question)
                assertEquals("What basic items belong in an emergency supply kit?", question.text.toString())
            }
        }
    }
}
