package io.github.exulansis404.callrecorder.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.data.Recording
import io.github.exulansis404.callrecorder.data.RecordingProvider

/** Plays a recording and shows everything that can be done with it. */
class PlayerActivity : BaseActivity() {
    private lateinit var recording: Recording
    private lateinit var player: Player
    private lateinit var seek: SeekBar
    private lateinit var play: ImageButton
    private lateinit var note: EditText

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
        findViewById<TextView>(R.id.details).text = listOfNotNull(
            recording.number.takeIf { recording.name != null },
            Format.day(this, recording.startedAt),
            Format.details(this, recording),
        ).joinToString("\n")
        if (savedInstanceState == null) note.setText(recording.note)

        if (!player.open(app.store.file(recording.id))) {
            Toast.makeText(this, R.string.cannot_play, Toast.LENGTH_LONG).show()
        }
        player.setBoost(app.settings.playbackBoost)
        setUpPlayback()
        setUpActions()
        showPosition()
        showBoost()
        showSpeed()
        showFavourite()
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
        onClick(R.id.boost) {
            val next = BOOSTS.keys.indexOf(app.settings.playbackBoost) + 1
            app.settings.playbackBoost = BOOSTS.keys.elementAt(next % BOOSTS.size)
            player.setBoost(app.settings.playbackBoost)
            showBoost()
        }
        onClick(R.id.speed) {
            player.speed = SPEEDS[(SPEEDS.indexOf(player.speed) + 1) % SPEEDS.size]
            showSpeed()
        }
    }

    private fun setUpActions() {
        onClick(R.id.favourite) {
            recording = recording.copy(favourite = !recording.favourite)
            app.store.setFavourite(recording.id, recording.favourite)
            showFavourite()
        }
        onClick(R.id.share) { actions.share(recording) }
        onClick(R.id.save) { chooseSaveLocation() }
        onClick(R.id.delete) { actions.delete(recording, ::finish) }
        val number = recording.number
        findViewById<View>(R.id.block).visibility = if (number == null) View.GONE else View.VISIBLE
        if (number != null) onClick(R.id.block) { actions.neverRecord(number) }
    }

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

    private fun showBoost() =
        findViewById<TextView>(R.id.boost).setText(BOOSTS[app.settings.playbackBoost] ?: R.string.boost_off)

    private fun showSpeed() {
        val text = player.speed.toString().removeSuffix(".0")
        findViewById<TextView>(R.id.speed).text = getString(R.string.speed, text)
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
        private val SPEEDS = listOf(1f, 1.5f, 2f)

        /** Gain in millibels and its label. */
        private val BOOSTS = linkedMapOf(
            0 to R.string.boost_off,
            1200 to R.string.boost_medium,
            2400 to R.string.boost_high,
        )
    }
}
