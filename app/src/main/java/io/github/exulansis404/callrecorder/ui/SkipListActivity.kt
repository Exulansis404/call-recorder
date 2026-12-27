package io.github.exulansis404.callrecorder.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.view.View
import android.widget.TextView
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.app
import io.github.exulansis404.callrecorder.data.Contacts

/** Phone numbers whose calls are never recorded. */
class SkipListActivity : BaseActivity() {
    private lateinit var options: OptionList

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.skip_list)
        options = OptionList(findViewById(R.id.options))
        findViewById<TextView>(R.id.action).apply {
            visibility = View.VISIBLE
            setText(R.string.add_contact)
            setOnClickListener { pickContact() }
        }
        showNumbers()
    }

    private fun showNumbers() {
        options.clear()
        val numbers = app.settings.skippedNumbers
        if (numbers.isEmpty()) {
            options.action(R.string.skip_list_empty, getString(R.string.skip_list_empty_help))
            return
        }
        numbers.map { it to Contacts.nameOf(this, it) }.sortedBy { (number, name) -> name ?: number }
            .forEach { (number, name) ->
                options.action(name ?: number, number.takeIf { name != null }, R.drawable.ic_delete) {
                    app.settings.unskip(number)
                    showNumbers()
                }
            }
    }

    private fun pickContact() = try {
        startActivityForResult(Intent(Intent.ACTION_PICK, Phone.CONTENT_URI), REQUEST_CONTACT)
    } catch (_: ActivityNotFoundException) {
        // There is no contacts app on this phone.
    }

    @Deprecated("The replacement is not part of the Android framework.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val contact = data?.data
        if (requestCode != REQUEST_CONTACT || resultCode != RESULT_OK || contact == null) return
        contentResolver.query(contact, arrayOf(Phone.NUMBER), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?.let(app.settings::skip)
        showNumbers()
    }

    private companion object {
        const val REQUEST_CONTACT = 1
    }
}
