package io.github.exulansis404.callrecorder.ui

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.EditText
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.RecorderService
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.data.Filter
import io.github.exulansis404.callrecorder.data.Recording
import io.github.exulansis404.callrecorder.notice.CountryRules
import io.github.exulansis404.callrecorder.notice.Rule
import io.github.exulansis404.callrecorder.update.UpdatePrompt
import io.github.exulansis404.callrecorder.update.Updater
import java.util.Locale

/** The list of recordings. */
class MainActivity : BaseActivity() {
    private lateinit var search: EditText
    private lateinit var filters: ViewGroup

    private val actions = RecordingActions(this)
    private val adapter = RecordingAdapter { app.store.setFavourite(it.id, !it.favourite) }
    private var filter = Filter.ALL

    private val refreshList = { showRecordings() }
    private val refreshStatus = { showStatus() }
    private val checkForUpdate = Runnable {
        Updater.check(HOUR_MS) { if (started) UpdatePrompt.showIfWelcome(this) }
    }
    private var started = false
    private var askForSetup = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        search = findViewById(R.id.search)
        filters = findViewById(R.id.filters)
        filter = Filter.entries[savedInstanceState?.getInt(STATE_FILTER) ?: 0]

        findViewById<View>(R.id.settings).setOnClickListener { open(SettingsActivity::class.java) }
        findViewById<ListView>(R.id.list).apply {
            emptyView = this@MainActivity.findViewById(R.id.empty)
            adapter = this@MainActivity.adapter
            setOnItemClickListener { _, _, position, _ -> play(this@MainActivity.adapter.getItem(position)) }
            setOnItemLongClickListener { _, row, position, _ ->
                showMenu(row, this@MainActivity.adapter.getItem(position))
                true
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(text: Editable) = showRecordings()
        })
        Filter.entries.forEachIndexed { index, value ->
            filters.getChildAt(index).setOnClickListener {
                filter = value
                showRecordings()
            }
        }
        askForSetup = savedInstanceState == null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_FILTER, filter.ordinal)
    }

    override fun onStart() {
        super.onStart()
        started = true
        openFirstSteps()
        app.store.changes.add(refreshList)
        RecorderService.state.add(refreshStatus)
        app.account.changes.add(refreshStatus)
        app.account.refreshIfOlderThan(if (app.account.mayRecord) HOUR_MS else 0)
        window.decorView.postDelayed(checkForUpdate, UPDATE_DELAY_MS)
        showRecordings()
        showStatus()
    }

    override fun onStop() {
        super.onStop()
        app.store.changes.remove(refreshList)
        RecorderService.state.remove(refreshStatus)
        app.account.changes.remove(refreshStatus)
        window.decorView.removeCallbacks(checkForUpdate)
        started = false
    }

    private fun openFirstSteps() {
        if (!app.settings.agreed) return open(TermsActivity::class.java)
        if (askForSetup && !Setup.isComplete(this)) open(SetupActivity::class.java)
        askForSetup = false
    }

    private fun showRecordings() {
        Filter.entries.forEachIndexed { index, value -> filters.getChildAt(index).isSelected = value == filter }
        adapter.items = app.store.search(search.text.toString(), filter)
        val filtered = filter != Filter.ALL || search.text.isNotBlank()
        findViewById<TextView>(R.id.empty_title).setText(if (filtered) R.string.no_results else R.string.no_recordings)
        findViewById<TextView>(R.id.empty_text)
            .setText(if (filtered) R.string.no_results_help else R.string.no_recordings_help)
    }

    private fun showStatus() {
        val service = RecorderService.instance
        val since = service?.recordingSince
        val time = findViewById<Chronometer>(R.id.status_time)
        time.stop()
        time.visibility = View.GONE
        when {
            !Setup.isComplete(this) -> showStatus(R.string.setup_needed, R.string.set_up) {
                open(SetupActivity::class.java)
            }
            since != null -> {
                showStatus(R.string.recording_call, R.string.stop) { service.stopRecording() }
                time.base = SystemClock.elapsedRealtime() - (System.currentTimeMillis() - since)
                time.visibility = View.VISIBLE
                time.start()
            }
            CountryRules.here(this) == Rule.OFF -> {
                val country = Locale("", CountryRules.country(this).orEmpty()).displayCountry
                showStatus(getString(R.string.country_off_status, country), R.string.details) { open(TermsActivity::class.java) }
            }
            !app.settings.callRecording -> showStatus(R.string.recording_is_off, R.string.turn_on) {
                app.settings.callRecording = true
                showStatus()
            }
            !app.account.mayRecord -> showAccountStatus()
            service?.hasCall == true -> showStatus(R.string.call_in_progress, R.string.record_now) {
                service.recordCurrentCall()
            }
            else -> findViewById<View>(R.id.status).visibility = View.GONE
        }
    }

    private fun showAccountStatus() {
        val account = app.account
        val text = when {
            !account.signedIn -> R.string.sign_in_needed
            account.state == "approval" -> R.string.state_approval
            account.state == "blocked" -> R.string.state_blocked
            account.state == "active" -> R.string.state_offline_help
            else -> R.string.state_none_help
        }
        showStatus(text, if (account.signedIn) R.string.details else R.string.sign_in) { open(AccountActivity::class.java) }
    }

    private fun showStatus(text: Int, action: Int, onAction: () -> Unit) = showStatus(getString(text), action, onAction)

    private fun showStatus(text: String, action: Int, onAction: () -> Unit) {
        findViewById<View>(R.id.status).visibility = View.VISIBLE
        findViewById<TextView>(R.id.status_text).text = text
        findViewById<TextView>(R.id.status_action).apply {
            setText(action)
            setOnClickListener { onAction() }
        }
    }

    private fun play(recording: Recording) =
        startActivity(Intent(this, PlayerActivity::class.java).putExtra(PlayerActivity.EXTRA_ID, recording.id))

    private fun showMenu(anchor: View, recording: Recording) = PopupMenu(this, anchor).apply {
        menu.add(R.string.share).setOnMenuItemClickListener { actions.share(recording); true }
        recording.number?.let { number ->
            menu.add(R.string.never_record).setOnMenuItemClickListener { actions.neverRecord(number); true }
        }
        menu.add(R.string.delete).setOnMenuItemClickListener { actions.delete(recording); true }
    }.show()

    private fun open(screen: Class<*>) = startActivity(Intent(this, screen))

    private companion object {
        const val STATE_FILTER = "filter"
        const val HOUR_MS = 60 * 60 * 1000L
        const val UPDATE_DELAY_MS = 1_500L
    }
}
