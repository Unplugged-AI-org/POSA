package ai.unplugged.posa

import android.app.Dialog
import android.content.Intent
import android.database.SQLException
import android.graphics.Rect
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors
import java.util.concurrent.Future

class MainActivity : PosaActivity() {
    private val catalog by lazy {
        ReviewedCatalog.load(assets.open(ReviewedCatalog.ASSET_PATH))
    }
    private val guide by lazy {
        assets.open(FieldGuide.ASSET_PATH).bufferedReader(Charsets.UTF_8).use { FieldGuide.fromJson(it.readText()) }
    }
    private val preferences by lazy { getSharedPreferences("setup", MODE_PRIVATE) }
    private val searchWorker = Executors.newSingleThreadExecutor()
    // The search worker owns the ONNX session, including its creation and disposal.
    private var snowflake: SnowflakeSearch? = null
    private var searchTask: Future<*>? = null
    private var searchRevision = 0
    private var askHeader: ViewGroup? = null
    private var attachment: AskHandoff? = null
    private var checklistRevision = 0
    private var clearSubmittedAnswer: (() -> Unit)? = null
    private var detailDialog: Dialog? = null
    private var detailCardId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        attachment = AskHandoff.from(savedInstanceState?.getBundle("attachment"))
        if (preferences.getBoolean("opened_ask", false)) {
            showAsk(savedInstanceState)
        } else {
            showPage(R.layout.welcome)
            findViewById<Button>(R.id.open_privacy).setOnClickListener { openPrivacy() }
            findViewById<Button>(R.id.open_ask).setOnClickListener {
                preferences.edit().putBoolean("opened_ask", true).apply()
                showAsk(null)
            }
        }
        if (savedInstanceState == null && intent.action == ACTION_OPEN_MAP) openMap()
    }

    override fun onResume() {
        super.onResume()
        // Back does not return an attachment result. Read the attached trip, even if
        // the user has since selected a different one in Field Kit.
        val attached = attachment as? AskHandoff.Checklist ?: return
        val revision = ++checklistRevision
        FieldKitStore.databaseWorker.execute {
            val name = try {
                FieldKitStore(applicationContext).use { it.tripName(attached.id) }
            } catch (error: SQLException) {
                Log.e("POSA", "Could not refresh the attached trip name", error)
                null
            }
            if (name == null || name == attached.name) return@execute
            runOnUiThread {
                if (isDestroyed || isFinishing || revision != checklistRevision || attachment !== attached) {
                    return@runOnUiThread
                }
                // A rename leaves the current question, answer and scroll position intact.
                attachment = attached.copy(name = name)
                displayAttachment()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_OPEN_MAP) openMap()
    }

    private fun showPage(layout: Int) {
        setContentView(layout)
        applyInsets(findViewById(R.id.page))
        findViewById<Button>(R.id.open_map).setOnClickListener { openMap() }
        findViewById<Button>(R.id.open_field_kit).setOnClickListener { openFieldKit() }
    }

    private fun openMap() = openForAsk(Intent(this, MapActivity::class.java))

    private fun openFieldKit() = openForAsk(Intent(this, FieldKitActivity::class.java))

    private fun openPrivacy() = startActivity(Intent(this, PrivacyActivity::class.java))

    private fun openForAsk(destination: Intent) = startActivityForResult(destination, ASK_CONTEXT)

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != ASK_CONTEXT || resultCode != RESULT_OK) return
        val selected = AskHandoff.from(data?.extras) ?: return
        if (askHeader == null) {
            preferences.edit().putBoolean("opened_ask", true).apply()
            showAsk(null)
        }
        setAttachment(selected)
    }

    private fun setAttachment(selected: AskHandoff?) {
        attachment = selected
        clearSubmittedAnswer?.invoke()
        displayAttachment()
        findViewById<ListView>(android.R.id.list).setSelection(0)
    }

    private fun displayAttachment() {
        val header = askHeader ?: return
        val attached = attachment
        header.findViewById<View>(R.id.attachment).visibility = if (attached == null) View.GONE else View.VISIBLE
        if (attached == null) return
        val label = header.findViewById<TextView>(R.id.context_label)
        val reopen = header.findViewById<Button>(R.id.return_to_context)
        when (attached) {
            is AskHandoff.Place -> {
                val coordinates = getString(R.string.waypoint_coordinates, attached.latitude, attached.longitude)
                label.text = getString(R.string.attached_place, attached.name, coordinates)
                reopen.setText(R.string.return_to_place)
            }
            is AskHandoff.Checklist -> {
                label.text = getString(R.string.attached_checklist, attached.name)
                reopen.setText(R.string.return_to_checklist)
            }
        }
        reopen.setOnClickListener { openForAsk(attached.destination(this)) }
    }

    private fun showAsk(state: Bundle?) {
        showPage(R.layout.ask_page)
        val page = findViewById<ListView>(android.R.id.list)
        page.setItemsCanFocus(true)
        val header = layoutInflater.inflate(R.layout.ask, page, false) as ViewGroup
        val shortcuts = findViewById<View>(R.id.ask_shortcuts)
        page.setOnApplyWindowInsetsListener { _, insets ->
            val typing = insets.isVisible(WindowInsets.Type.ime())
            // ListView refocuses the header on resize. Prefer the editor only while
            // typing, so expanding a source cannot pull focus back to the question.
            header.descendantFocusability = if (typing) ViewGroup.FOCUS_AFTER_DESCENDANTS
                else ViewGroup.FOCUS_BEFORE_DESCENDANTS
            shortcuts.visibility = if (typing) View.GONE else View.VISIBLE
            insets
        }
        header.findViewById<Button>(R.id.open_privacy).setOnClickListener { openPrivacy() }
        findViewById<Button>(R.id.find_on_map).setOnClickListener {
            openForAsk(Intent(this, MapAreasActivity::class.java))
        }
        header.findViewById<Button>(R.id.remove_context).setOnClickListener { setAttachment(null) }
        askHeader = header
        displayAttachment()
        page.addHeaderView(header, null, false)
        val results = ResultAdapter()
        page.adapter = results
        page.setOnItemClickListener { parent, _, position, _ ->
            (parent.getItemAtPosition(position) as? FieldCard)?.let { openFieldCard(it) }
        }
        val question = header.findViewById<EditText>(R.id.question)
        // Wrap the example without switching the keyboard's Search action to a newline.
        question.setHorizontallyScrolling(false)
        question.maxLines = 6
        // ListView tries to reveal the bottom of the focused row on resize. The Ask
        // header can include a whole article, so keep the editor in view instead.
        page.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val height = bottom - top
            if (question.isFocused && height < oldBottom - oldTop) {
                val offset = header.top.coerceAtMost(height - question.bottom).coerceAtLeast(-question.top)
                page.post {
                    if (question.isFocused) page.setSelectionFromTop(0, offset)
                }
            }
        }
        val answer = header.findViewById<Button>(R.id.answer)
        val status = header.findViewById<TextView>(R.id.status)
        val evidenceNotice = header.findViewById<TextView>(R.id.evidence_notice)
        val reviewedCard = header.findViewById<View>(R.id.reviewed_card)
        val source = header.findViewById<View>(R.id.source)
        val toggle = header.findViewById<Button>(R.id.toggle_sources)

        fun scrollToHeading(heading: View) {
            page.post {
                if (!heading.isAttachedToWindow) return@post
                val bounds = Rect()
                heading.getDrawingRect(bounds)
                header.offsetDescendantRectToMyCoords(heading, bounds)
                page.setSelectionFromTop(0, -bounds.top)
            }
        }

        fun restorePosition(saved: Bundle) {
            // Restore after the ranked rows have been added and the list has its final height.
            val revision = searchRevision
            page.post {
                if (page.isAttachedToWindow && searchRevision == revision) {
                    page.setSelectionFromTop(saved.getInt("first_result_row"), saved.getInt("first_result_offset"))
                }
            }
        }

        fun showSource(expanded: Boolean) {
            source.visibility = if (expanded) View.VISIBLE else View.GONE
            toggle.setText(if (expanded) R.string.hide_sources else R.string.show_sources)
            toggle.stateDescription = getString(
                if (expanded) R.string.sources_expanded else R.string.sources_collapsed
            )
        }

        fun clearAnswer() {
            searchRevision++
            searchTask?.cancel(false)
            results.show(emptyList())
            status.visibility = View.GONE
            evidenceNotice.visibility = View.GONE
            reviewedCard.visibility = View.GONE
            showSource(false)
        }

        clearSubmittedAnswer = ::clearAnswer

        fun showAnswer(restore: Bundle? = null) {
            clearAnswer()
            val query = question.text.toString()
            status.visibility = View.VISIBLE
            val reviewed = catalog.match(query)
            if (reviewed != null) {
                status.setText(R.string.reviewed)
                bindCard(header, reviewed)
                reviewedCard.visibility = View.VISIBLE
                showSource(restore?.getBoolean("expanded") == true)
                if (restore == null) scrollToHeading(status) else restorePosition(restore)
                return
            }

            status.setText(R.string.searching)
            val revision = searchRevision
            searchTask = searchWorker.submit {
                val result = try {
                    val engine = snowflake ?: SnowflakeSearch.open(assets).also { snowflake = it }
                    val ranked = engine.searchWithEvidence(query)
                    guide.cardsInRankOrder(ranked.cardIds) to ranked.showEvidenceNotice
                } catch (failure: Exception) {
                    Log.e("POSA", "Offline card retrieval failed", failure)
                    null
                }
                runOnUiThread {
                    if (revision != searchRevision || isDestroyed || isFinishing) return@runOnUiThread
                    if (result == null) {
                        status.setText(R.string.search_failed)
                        scrollToHeading(status)
                        return@runOnUiThread
                    }
                    val (found, showEvidenceNotice) = result
                    evidenceNotice.visibility = if (showEvidenceNotice) View.VISIBLE else View.GONE
                    results.show(found)
                    status.text = resources.getQuantityString(R.plurals.related_cards, found.size, found.size)
                    if (restore == null) {
                        scrollToHeading(status)
                    } else {
                        restorePosition(restore)
                        found.firstOrNull { it.id == restore.getString("detail") }?.let {
                            openFieldCard(it, restore.getInt("detail_scroll"))
                        }
                    }
                }
            }
        }

        question.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun afterTextChanged(s: Editable?) {}
            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                answer.isEnabled = s.isNotBlank()
                answer.setText(if (catalog.match(s.toString()) == null) R.string.search else R.string.answer)
                clearAnswer()
            }
        })
        header.findViewById<Button>(R.id.example).setOnClickListener {
            question.setText(catalog.exampleQuestion)
            question.setSelection(question.length())
        }
        answer.setOnClickListener {
            window.insetsController?.hide(WindowInsets.Type.ime())
            question.clearFocus()
            showAnswer()
        }
        question.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH && answer.isEnabled) answer.performClick() else false
        }
        toggle.setOnClickListener {
            val expand = source.visibility != View.VISIBLE
            showSource(expand)
            // Keep the control above the excerpt in view for the return trip.
            if (expand) scrollToHeading(toggle)
        }
        question.setText(state?.getString("question").orEmpty())
        if (state?.getBoolean("submitted") == true) showAnswer(state)
    }

    private inner class ResultAdapter : BaseAdapter() {
        private var cards = emptyList<FieldCard>()

        fun show(newCards: List<FieldCard>) {
            if (cards.isEmpty() && newCards.isEmpty()) return
            cards = newCards
            notifyDataSetChanged()
        }

        override fun getCount() = cards.size
        override fun getItem(position: Int) = cards[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: layoutInflater.inflate(R.layout.field_result, parent, false)
            val card = getItem(position)
            row.findViewById<TextView>(R.id.result_title).text = card.title
            row.findViewById<TextView>(R.id.result_preview).text = card.summary
            return row
        }
    }

    private fun openFieldCard(card: FieldCard, scrollY: Int = 0) {
        val dialog = Dialog(this, R.style.PosaTheme)
        dialog.setContentView(R.layout.field_detail)
        val page = dialog.findViewById<ScrollView>(R.id.page)
        applyInsets(page)
        dialog.setTitle(card.title)
        dialog.findViewById<TextView>(R.id.field_title).text = card.title
        dialog.findViewById<TextView>(R.id.field_body).text = card.body
        dialog.findViewById<Button>(R.id.back_to_results).setOnClickListener { dialog.dismiss() }
        dialog.setOnDismissListener {
            detailCardId = null
            detailDialog = null
        }
        detailCardId = card.id
        detailDialog = dialog
        dialog.show()
        if (scrollY > 0) page.post { page.scrollTo(0, scrollY) }
    }

    private fun bindCard(header: View, card: ReviewedCard) {
        header.findViewById<TextView>(R.id.card_title).text = card.title
        header.findViewById<TextView>(R.id.card_body).text = buildString {
            append(card.summary)
            append(' ')
            append(getString(R.string.source_id))
            card.steps.forEachIndexed { index, step ->
                append("\n\n")
                append(getString(R.string.steps_format, index + 1, step))
            }
        }
        val source = card.source
        header.findViewById<TextView>(R.id.source_title).text = source.title
        header.findViewById<TextView>(R.id.source_section).text = source.section
        // On a reverse swipe at large text sizes, only the section may be on screen.
        // Give the heading one complete label independent of which children are visible.
        header.findViewById<View>(R.id.source_heading).contentDescription = getString(
            R.string.source_heading_description, getString(R.string.sources_heading),
            getString(R.string.source_id), source.title, source.section
        )
        header.findViewById<TextView>(R.id.source_excerpt).text = source.excerpt
        header.findViewById<TextView>(R.id.source_attribution).text =
            getString(R.string.source_attribution, source.publisher, source.url)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val header = askHeader ?: return
        val page = findViewById<ListView>(android.R.id.list)
        val question = header.findViewById<EditText>(R.id.question)
        outState.putBundle("attachment", attachment?.extras())
        outState.putString("question", question.text.toString())
        outState.putBoolean("submitted", header.findViewById<View>(R.id.status).visibility == View.VISIBLE)
        outState.putBoolean("expanded", header.findViewById<View>(R.id.source).visibility == View.VISIBLE)
        outState.putInt("first_result_row", page.firstVisiblePosition)
        outState.putInt("first_result_offset", (page.getChildAt(0)?.top ?: page.paddingTop) - page.paddingTop)
        outState.putString("detail", detailCardId)
        outState.putInt("detail_scroll", detailDialog?.findViewById<ScrollView>(R.id.page)?.scrollY ?: 0)
    }

    companion object {
        internal const val ACTION_OPEN_MAP = "ai.unplugged.posa.OPEN_MAP"
        private const val ASK_CONTEXT = 12
    }

    override fun onDestroy() {
        detailDialog?.dismiss()
        searchRevision++
        searchTask?.cancel(false)
        searchWorker.execute { snowflake?.close() }
        searchWorker.shutdown()
        super.onDestroy()
    }
}
