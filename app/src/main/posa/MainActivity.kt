package ai.unplugged.posa

import android.app.Activity
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private val catalog by lazy {
        ReviewedCatalog.load(assets.open(ReviewedCatalog.ASSET_PATH))
    }
    private val preferences by lazy { getSharedPreferences("setup", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
        }
        if (preferences.getBoolean("opened_ask", false)) {
            showAsk(savedInstanceState)
        } else {
            showPage(R.layout.welcome)
            findViewById<Button>(R.id.open_ask).setOnClickListener {
                preferences.edit().putBoolean("opened_ask", true).apply()
                showAsk(null)
            }
        }
    }

    private fun showPage(layout: Int) {
        setContentView(layout)
        val page = findViewById<ScrollView>(R.id.page)
        page.setOnApplyWindowInsetsListener { view, insets ->
            val edges = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
            )
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            insets
        }
        page.requestApplyInsets()
    }

    private fun showAsk(state: Bundle?) {
        showPage(R.layout.ask)
        val question = findViewById<EditText>(R.id.question)
        val answer = findViewById<Button>(R.id.answer)
        val status = findViewById<TextView>(R.id.status)
        val reviewedCard = findViewById<View>(R.id.reviewed_card)
        val source = findViewById<View>(R.id.source)
        val toggle = findViewById<Button>(R.id.toggle_sources)

        fun showSource(expanded: Boolean) {
            source.visibility = if (expanded) View.VISIBLE else View.GONE
            toggle.setText(if (expanded) R.string.hide_sources else R.string.show_sources)
        }

        fun showAnswer() {
            val card = catalog.match(question.text.toString())
            status.visibility = View.VISIBLE
            status.setText(if (card == null) R.string.unhandled else R.string.reviewed)
            if (card == null) return
            bindCard(card)
            reviewedCard.visibility = View.VISIBLE
        }

        question.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                answer.isEnabled = s.isNotBlank()
                status.visibility = View.GONE
                reviewedCard.visibility = View.GONE
                showSource(false)
            }
        })
        findViewById<Button>(R.id.example).setOnClickListener {
            question.setText(catalog.exampleQuestion)
            question.setSelection(question.length())
        }
        answer.setOnClickListener {
            window.insetsController?.hide(WindowInsets.Type.ime())
            question.clearFocus()
            showSource(false)
            showAnswer()
            scrollToHeading(status)
        }
        toggle.setOnClickListener {
            val expand = source.visibility != View.VISIBLE
            showSource(expand)
            if (expand) scrollToHeading(source)
        }

        question.setText(state?.getString("question").orEmpty())
        if (state?.getBoolean("submitted") == true) {
            showAnswer()
            showSource(state.getBoolean("expanded"))
        }
    }

    private fun bindCard(card: ReviewedCard) {
        findViewById<TextView>(R.id.card_title).text = card.title
        findViewById<TextView>(R.id.card_body).text = buildString {
            append(card.summary)
            append(' ')
            append(getString(R.string.source_id))
            card.steps.forEachIndexed { index, step ->
                append("\n\n")
                append(getString(R.string.steps_format, index + 1, step))
            }
        }
        val source = card.source
        findViewById<TextView>(R.id.source_title).text = source.title
        findViewById<TextView>(R.id.source_section).text = source.section
        findViewById<TextView>(R.id.source_excerpt).text = source.excerpt
        findViewById<TextView>(R.id.source_attribution).text =
            getString(R.string.source_attribution, source.publisher, source.url)
    }

    private fun scrollToHeading(heading: View) {
        val page = findViewById<ScrollView>(R.id.page)
        heading.post {
            val bounds = Rect()
            heading.getDrawingRect(bounds)
            page.offsetDescendantRectToMyCoords(heading, bounds)
            page.smoothScrollTo(0, bounds.top - page.paddingTop)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val question = findViewById<EditText>(R.id.question) ?: return
        outState.putString("question", question.text.toString())
        outState.putBoolean("submitted", findViewById<View>(R.id.status).visibility == View.VISIBLE)
        outState.putBoolean("expanded", findViewById<View>(R.id.source).visibility == View.VISIBLE)
    }
}
