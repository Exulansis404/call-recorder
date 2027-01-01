package io.github.exulansis404.callrecorder.ui

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.app.AlertDialog
import android.widget.Chronometer
import android.widget.EditText
import android.widget.ListView
import android.widget.Switch
import android.widget.TextView
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.CallEngine
import io.github.exulansis404.callrecorder.CallWatchService
import io.github.exulansis404.callrecorder.adb.ClearSoundKeeper
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.data.Filter
import io.github.exulansis404.callrecorder.data.Recording
import io.github.exulansis404.callrecorder.notice.CountryRules
import io.github.exulansis404.callrecorder.notice.Rule
import io.github.exulansis404.callrecorder.update.UpdatePrompt
import io.github.exulansis404.callrecorder.update.Updater
import io.github.exulansis404.callrecorder.update.WhatsNew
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
            setOnItemClickListener { _, _, position, _ ->
                val recording = this@MainActivity.adapter.getItem(position)
                if (this@MainActivity.adapter.selection == null) play(recording) else toggle(recording)
            }
            setOnItemLongClickListener { _, _, position, _ ->
                toggle(this@MainActivity.adapter.getItem(position))
                true
            }
        }
        setUpSelection()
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
        // First-time steps and the account gate are handled from onResume, once the screen is
        // unlocked and in front — opening screens from onStart stacks them behind the lock prompt.
        runCatching { CallWatchService.sync(this) }
        // Catch a dropped Shizuku (or Wireless debugging) when the user opens the app.
        runCatching { ClearSoundKeeper.refreshNotice(this) }
        app.store.changes.add(refreshList)
        CallEngine.state.add(refreshStatus)
        app.account.changes.add(refreshStatus)
        app.account.refreshIfOlderThan(if (app.account.mayRecord) HOUR_MS else 0)
        window.decorView.postDelayed(checkForUpdate, UPDATE_DELAY_MS)
        showRecordings()
        showStatus()
        showHero()
        if (app.settings.agreed) WhatsNew.showIfUpdated(this)
    }

    override fun onResume() {
        super.onResume()
        // Only once unlocked and approved — a walled user should see the sign-in wall, not Setup.
        if (!isLocked && app.account.mayRecord) openFirstSteps()
    }

    override fun onStop() {
        super.onStop()
        app.store.changes.remove(refreshList)
        CallEngine.state.remove(refreshStatus)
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
        // Nothing stays chosen that can no longer be seen.
        adapter.selection?.let { chosen -> select(chosen intersect adapter.items.map { it.id }.toSet()) }
        val filtered = filter != Filter.ALL || search.text.isNotBlank()
        findViewById<TextView>(R.id.empty_title).setText(if (filtered) R.string.no_results else R.string.no_recordings)
        findViewById<TextView>(R.id.empty_text)
            .setText(if (filtered) R.string.no_results_help else R.string.no_recordings_help)
        showHero()
    }

    /** The dashboard tile: recording state, a live waveform, and a count. */
    private fun showHero() {
        val wanted = app.settings.callRecording
        // Only say "Recording all calls" when it can actually happen — otherwise the banner lies.
        val ready = wanted && Setup.isComplete(this) && CountryRules.here(this) != Rule.OFF && app.account.mayRecord
        findViewById<TextView>(R.id.hero_state).setText(
            when {
                ready -> R.string.dash_recording
                wanted -> R.string.dash_not_ready
                else -> R.string.dash_off
            },
        )
        findViewById<View>(R.id.hero_dot).alpha = if (ready) 1f else 0.4f
        findViewById<TextView>(R.id.stat_count).text = app.store.count().toString()
        findViewById<TextView>(R.id.stat_apps).text = app.store.sourceCount().toString()
        val hours = app.store.durationSince(System.currentTimeMillis() - WEEK_MS) / 3_600_000.0
        findViewById<TextView>(R.id.stat_week).text = getString(R.string.dash_hours, String.format("%.1f", hours))
        bindTile(R.id.tile1, 0)
        bindTile(R.id.tile2, 1)
    }

    private fun bindTile(containerId: Int, slot: Int) {
        val root = findViewById<View>(containerId)
        val tile = HomeTiles.byId(app.settings.homeTiles.getOrNull(slot) ?: HomeTiles.all[slot].id)
        root.findViewById<TextView>(R.id.tile_title).setText(tile.titleRes)
        val switch = root.findViewById<Switch>(R.id.tile_switch)
        val chevron = root.findViewById<View>(R.id.tile_chevron)
        val sub = root.findViewById<TextView>(R.id.tile_sub)
        val toggle = tile.toggle
        if (toggle != null) {
            switch.visibility = View.VISIBLE
            chevron.visibility = View.GONE
            val checked = toggle.get(app.settings)
            sub.setText(if (checked) toggle.onRes else toggle.offRes)
            switch.setOnCheckedChangeListener(null)
            switch.isChecked = checked
            switch.setOnCheckedChangeListener { _, value ->
                val block = if (value) toggle.guard?.invoke(this) else null
                if (block != null) {
                    // Can't turn this on yet — say why and send them to set it up, don't fake it.
                    refuse(block, action = R.string.clear_sound_setup) {
                        startActivity(Intent(this, ClearSoundActivity::class.java))
                    }
                    bindTile(containerId, slot) // revert the switch to its real state
                    return@setOnCheckedChangeListener
                }
                toggle.set(app.settings, value)
                sub.setText(if (value) toggle.onRes else toggle.offRes)
                showHero()
            }
        } else {
            switch.visibility = View.GONE
            chevron.visibility = View.VISIBLE
            sub.text = ""
        }
        root.setOnClickListener { tile.open(this) }
        root.setOnLongClickListener { pickTile(slot); true }
    }

    private fun pickTile(slot: Int) {
        val labels = HomeTiles.all.map { getString(it.titleRes) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.dash_choose)
            .setItems(labels) { _, which ->
                val tiles = app.settings.homeTiles.toMutableList()
                while (tiles.size < 2) tiles.add(HomeTiles.all[tiles.size].id)
                tiles[slot] = HomeTiles.all[which].id
                app.settings.homeTiles = tiles
                showHero()
            }
            .show()
    }

    /** Hides the whole app behind a sign-in / approval wall until the account may record. */
    private fun gate(walled: Boolean) {
        val visibility = if (walled) View.GONE else View.VISIBLE
        for (id in listOf(R.id.hero, R.id.tiles, R.id.search, R.id.filters, R.id.list_area)) {
            findViewById<View>(id).visibility = visibility
        }
    }

    private fun showStatus() {
        // Until the account is approved and may record, the app shows only the sign-in / approval
        // wall — nothing else works. Approved testers keep working offline (the licence is cached).
        if (!app.account.mayRecord) {
            gate(true)
            findViewById<Chronometer>(R.id.status_time).apply { stop(); visibility = View.GONE }
            showAccountStatus()
            return
        }
        gate(false)
        val service = CallEngine.active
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

    // Choosing several recordings

    /** Starts choosing, or changes what is chosen. Null ends it. */
    private fun select(ids: Set<Long>?) {
        adapter.selection = ids
        findViewById<View>(R.id.header).visibility = if (ids == null) View.VISIBLE else View.GONE
        findViewById<View>(R.id.selection).visibility = if (ids == null) View.GONE else View.VISIBLE
        findViewById<View>(R.id.hero).visibility = if (ids == null) View.VISIBLE else View.GONE
        backAction = if (ids == null) null else ({ select(null) })
        if (ids == null) return
        findViewById<TextView>(R.id.selection_count).text = getString(R.string.selected_count, ids.size)
        findViewById<View>(R.id.selection_delete).visibility = if (ids.isEmpty()) View.INVISIBLE else View.VISIBLE
    }

    private fun toggle(recording: Recording) {
        val chosen = adapter.selection.orEmpty()
        select(if (recording.id in chosen) chosen - recording.id else chosen + recording.id)
    }

    private fun setUpSelection() {
        findViewById<View>(R.id.select).setOnClickListener { if (adapter.count > 0) select(emptySet()) }
        findViewById<View>(R.id.selection_close).setOnClickListener { select(null) }
        findViewById<View>(R.id.selection_all).setOnClickListener {
            val all = adapter.items.map { it.id }.toSet()
            select(if (adapter.selection == all) emptySet() else all)
        }
        findViewById<View>(R.id.selection_delete).setOnClickListener {
            val chosen = adapter.items.filter { it.id in adapter.selection.orEmpty() }
            if (chosen.isNotEmpty()) actions.delete(chosen) { select(null) }
        }
    }

    private fun open(screen: Class<*>) = startActivity(Intent(this, screen))

    private companion object {
        const val STATE_FILTER = "filter"
        const val HOUR_MS = 60 * 60 * 1000L
        const val UPDATE_DELAY_MS = 1_500L
        const val WEEK_MS = 7 * 24 * 60 * 60 * 1000L
    }
}
