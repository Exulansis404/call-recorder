package io.github.exulansis404.callrecorder.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.data.Recording
import io.github.exulansis404.callrecorder.data.RecordingProvider

/** A popup over the list that plays a recording right away, with everything that can be done with it. */
class PlayerActivity : BaseActivity() {
    private lateinit var recording: Recording
    private lateinit var player: Player
    private lateinit var seek: SeekBar
    private lateinit var play: ImageButton
    private lateinit var note: EditText

    override val themeOverlay = R.style.PopupOverlay

    private val actions = RecordingActions(this)
    private val updatePosition = Runnable { showPosition() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        seek = findViewById(R.id.seek)
        play = findViewById(R.id.play)
        note = findViewById(R.id.note)
        player = Player(this, ::showPosition)
        recording = app.store.find(intent.getLongExtra(EXTRA_ID, 0)) ?: return finish()

        title = Format.title(this, recording)
        window.setDimAmount(DIM)
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        onClick(R.id.outside, ::finish)
        findViewById<TextView>(R.id.details).text = listOfNotNull(
            recording.number.takeIf { recording.name != null },
            Format.day(this, recording.startedAt),
            Format.details(this, recording),
        ).joinToString("\n")
        if (savedInstanceState == null) note.setText(recording.note)
        if (recording.note.isNotEmpty()) note.visibility = View.VISIBLE

        if (!player.open(app.store.file(recording.id))) {
            Toast.makeText(this, R.string.cannot_play, Toast.LENGTH_LONG).show()
        }
        player.setBoost(app.settings.playbackBoost)
        setUpPlayback()
        setUpActions()
        showPosition()
        showFavourite()
        if (savedInstanceState == null) player.play()
    }

    override fun onPause() {
        super.onPause()
        player.pause()
        val text = note.text.toString().trim()
        if (::recording.isInitialized && text != recording.note) {
            app.store.setNote(recording.id, text)
            recording = recording.copy(note = text)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        play.removeCallbacks(updatePosition)
        player.release()
    }

    private fun setUpPlayback() {
        seek.max = player.duration
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, position: Int, fromUser: Boolean) {
                if (fromUser) player.seekTo(position)
                findViewById<TextView>(R.id.elapsed).text = Format.duration(position.toLong())
            }

            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        findViewById<TextView>(R.id.total).text = Format.duration(player.duration.toLong())
        play.setOnClickListener { player.toggle() }
        onClick(R.id.rewind) { jump(-JUMP_MS) }
        onClick(R.id.forward) { jump(JUMP_MS) }
    }

    private fun setUpActions() {
        onClick(R.id.favourite) {
            recording = recording.copy(favourite = !recording.favourite)
            app.store.setFavourite(recording.id, recording.favourite)
            showFavourite()
        }
        onClick(R.id.share) { actions.share(recording) }
        onClick(R.id.delete) { actions.delete(listOf(recording), ::finish) }
        onClick(R.id.edit_note, ::editNote)
        onClick(R.id.more, ::showMore)
    }

    private fun editNote() {
        note.visibility = View.VISIBLE
        note.requestFocus()
        note.setSelection(note.length())
        getSystemService(InputMethodManager::class.java).showSoftInput(note, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun showMore() = PopupMenu(this, findViewById(R.id.more)).apply {
        val speeds = menu.addSubMenu(getString(R.string.speed, name(player.speed)))
        SPEEDS.forEachIndexed { index, speed ->
            speeds.add(1, index, index, "${name(speed)}×").setChecked(speed == player.speed)
                .setOnMenuItemClickListener { player.speed = speed; true }
        }
        speeds.setGroupCheckable(1, true, true)
        val boosts = menu.addSubMenu(R.string.boost)
        BOOSTS.entries.forEachIndexed { index, (gain, label) ->
            boosts.add(1, index, index, label).setChecked(gain == app.settings.playbackBoost).setOnMenuItemClickListener {
                app.settings.playbackBoost = gain
                player.setBoost(gain)
                true
            }
        }
        boosts.setGroupCheckable(1, true, true)
        menu.add(R.string.save_copy).setOnMenuItemClickListener { chooseSaveLocation(); true }
        recording.number?.let { number ->
            menu.add(R.string.never_record).setOnMenuItemClickListener { actions.neverRecord(number); true }
        }
    }.show()

    private fun name(speed: Float) = speed.toString().removeSuffix(".0")

    private fun jump(milliseconds: Int) {
        player.seekTo(player.position + milliseconds)
        showPosition()
    }

    private fun showPosition() {
        val playing = player.isPlaying
        seek.progress = player.position
        findViewById<TextView>(R.id.elapsed).text = Format.duration(player.position.toLong())
        play.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        play.contentDescription = getString(if (playing) R.string.pause else R.string.play)
        play.removeCallbacks(updatePosition)
        if (playing) play.postDelayed(updatePosition, 250)
    }

    private fun showFavourite() = findViewById<ImageButton>(R.id.favourite)
        .setImageResource(if (recording.favourite) R.drawable.ic_star else R.drawable.ic_star_outline)

    private fun chooseSaveLocation() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(RecordingProvider.MIME_TYPE)
            .putExtra(Intent.EXTRA_TITLE, RecordingProvider.fileName(this, recording))
        try {
            startActivityForResult(intent, REQUEST_SAVE)
        } catch (_: ActivityNotFoundException) {
            actions.share(recording)
        }
    }

    @Deprecated("The replacement is not part of the Android framework.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val target = data?.data
        if (requestCode == REQUEST_SAVE && resultCode == RESULT_OK && target != null) save(target)
    }

    private fun save(target: Uri) {
        val file = app.store.file(recording.id)
        Thread {
            val saved = runCatching {
                contentResolver.openOutputStream(target)!!.use { output -> file.inputStream().use { it.copyTo(output) } }
            }.isSuccess
            runOnUiThread {
                Toast.makeText(this, if (saved) R.string.saved else R.string.not_saved, Toast.LENGTH_SHORT).show()
            }
        }.start()
    }

    private fun onClick(id: Int, action: () -> Unit) = findViewById<View>(id).setOnClickListener { action() }

    companion object {
        const val EXTRA_ID = "id"

        private const val REQUEST_SAVE = 1
        private const val JUMP_MS = 10_000
        private const val DIM = 0.6f
        private val SPEEDS = listOf(1f, 1.5f, 2f)

        /** Gain in millibels and its label. */
        private val BOOSTS = linkedMapOf(
            0 to R.string.boost_off,
            1200 to R.string.boost_medium,
            2400 to R.string.boost_high,
        )
    }
}
