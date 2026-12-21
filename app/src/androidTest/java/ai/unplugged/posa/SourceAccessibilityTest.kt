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
                checkSourceOrder(list)
            }
            step(::checkOpen)
            screen.recreate()
            instrumentation.waitForIdleSync()
            step(::checkOpen)
            step { it.findViewById<Button>(R.id.toggle_sources).performClick() }
            fun checkClosed(activity: MainActivity, prompt: String) {
                assertFalse(activity.findViewById<View>(R.id.source).isShown)
                val toggle = activity.findViewById<Button>(R.id.toggle_sources)
                assertEquals("Show sources (1)", toggle.text.toString())
                assertEquals("Collapsed", toggle.createAccessibilityNodeInfo().stateDescription)
                val question = activity.findViewById<EditText>(R.id.question)
                assertEquals(prompt, question.text.toString())
                val children = arrayListOf<View>()
                activity.findViewById<ListView>(android.R.id.list).addChildrenForAccessibility(children)
                assertTrue(toggle in children)
                assertFalse(children.any { it.id in sourceStops })
            }
            step { checkClosed(it, "What basic items belong in an emergency supply kit?") }

            val second = "What should a basic emergency kit include?"
            step { it.findViewById<EditText>(R.id.question).setText(second) }
            step { it.findViewById<Button>(R.id.answer).performClick() }
            step { checkClosed(it, second) }
            step { it.findViewById<Button>(R.id.toggle_sources).performClick() }
            step(::checkOpen)
            step { it.findViewById<Button>(R.id.toggle_sources).performClick() }
            step { checkClosed(it, second) }
        }
    }

    private val sourceStops = listOf(R.id.source_heading, R.id.source_excerpt, R.id.source_attribution)

    // Check the actual accessibility children in reading order. TalkBack speech and
    // auto-scrolling across a long passage still need a device swipe walkthrough.
    private fun checkSourceOrder(list: ListView) {
        val children = arrayListOf<View>()
        list.addChildrenForAccessibility(children)
        val order = children.map { it.id }.dropWhile { it != R.id.toggle_sources }
        assertEquals(listOf(R.id.toggle_sources) + sourceStops, order)
        val heading = list.findViewById<View>(R.id.source_heading)
        val node = heading.createAccessibilityNodeInfo()
        assertTrue(node.isScreenReaderFocusable && node.isHeading)
        assertEquals(
            "Source excerpts and citations. [S1]. Build A Kit. Basic emergency supply kit.",
            node.contentDescription
        )
        val title = heading.findViewById<TextView>(R.id.source_title)
        assertTrue(title.isShown && title.isImportantForAccessibility)
        assertEquals("Build A Kit", title.text.toString())
        val catalog = ReviewedCatalog.load(list.resources.assets.open(ReviewedCatalog.ASSET_PATH))
        val question = list.findViewById<EditText>(R.id.question).text.toString()
        val source = requireNotNull(catalog.match(question)).source
        val passage = list.findViewById<TextView>(R.id.source_excerpt)
        assertEquals(source.excerpt, passage.text.toString())
        val credit = list.findViewById<TextView>(R.id.source_attribution)
        assertEquals("Ready.gov\nhttps://www.ready.gov/kit", credit.text.toString())
    }
}
