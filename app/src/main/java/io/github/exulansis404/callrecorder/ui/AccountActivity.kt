package io.github.exulansis404.callrecorder.ui

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import io.github.exulansis404.callrecorder.R
import io.github.exulansis404.callrecorder.account.Account
import io.github.exulansis404.callrecorder.app
import java.text.DateFormat
import java.util.Date

/** Signing in, the current plan, the free trial and paying. Also where the browser returns to. */
class AccountActivity : BaseActivity() {
    private lateinit var options: OptionList
    private var busy = false
    private val account: Account
        get() = app.account
    private val refreshScreen = { show() }

    /** Shows an approval as soon as it is given, without a tap. */
    private val watchForApproval = object : Runnable {
        override fun run() {
            if (account.state == "approval" || account.payment == "waiting") account.refreshIfOlderThan(RECENT_MS)
            window.decorView.postDelayed(this, WATCH_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        setTitle(R.string.account)
        options = OptionList(findViewById(R.id.options))
        if (savedInstanceState == null) finishSignIn(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        finishSignIn(intent)
    }

    override fun onStart() {
        super.onStart()
        account.changes.add(refreshScreen)
        account.refreshIfOlderThan(RECENT_MS)
        window.decorView.postDelayed(watchForApproval, WATCH_MS)
        show()
    }

    override fun onStop() {
        super.onStop()
        account.changes.remove(refreshScreen)
        window.decorView.removeCallbacks(watchForApproval)
    }

    private fun show() {
        options.clear()
        if (account.signedIn) showAccount() else showSignIn()
    }

    // Signing in

    private fun showSignIn() {
        options.text(R.string.sign_in_intro)
        showButton(if (busy) R.string.please_wait else R.string.sign_in_google) {
            if (!busy) openBrowser(account.beginSignIn())
        }
    }

    private fun finishSignIn(intent: Intent) {
        val code = intent.data?.getQueryParameter("code") ?: return
        intent.data = null
        busy = true
        account.finishSignIn(code, ::onAnswer)
    }

    private fun openBrowser(url: String) = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
    }

    // The account

    private fun showAccount() {
        options.action(account.name, "${account.email}\n${account.number}", null) {}
        options.action(stateTitle(), stateText(), if (account.mayRecord) R.drawable.ic_done else null, ::refresh)
        if (account.message.isNotBlank()) options.action(R.string.message_from_developer, account.message)
        if (account.payment == "waiting") options.action(R.string.payment_waiting, getString(R.string.payment_waiting_help))
        if (account.payment == "rejected") options.action(R.string.payment_rejected, getString(R.string.payment_rejected_help))
        showPlans()
        options.section(R.string.help)
        options.action(R.string.report, getString(R.string.report_help), R.drawable.ic_next) { ReportDialog.show(this) }
        options.action(R.string.sign_out, getString(R.string.sign_out_help), null, ::askToSignOut)
        if (account.trialAvailable) {
            showButton(R.string.start_trial) { act { account.startTrial(::onAnswer) } }
        } else {
            findViewById<View>(R.id.action).visibility = View.GONE
        }
    }

    private fun stateTitle() = when {
        account.mayRecord -> R.string.recording_unlocked
        account.state == "approval" -> R.string.state_approval
        account.state == "blocked" -> R.string.state_blocked
        account.state == "active" -> R.string.state_offline
        account.state == "expired" -> R.string.state_expired
        else -> R.string.state_none
    }

    private fun stateText(): String {
        val until = DateFormat.getDateInstance(DateFormat.LONG).format(Date(account.until))
        return when {
            account.mayRecord && account.until == Account.LIFETIME -> getString(R.string.plan_lifetime)
            account.mayRecord && account.until > 0 -> getString(R.string.plan_until, currentPlanName(), until)
            account.mayRecord -> currentPlanName()
            account.state == "approval" -> getString(R.string.state_approval_help)
            account.state == "blocked" -> getString(R.string.state_blocked_help)
            account.state == "active" -> getString(R.string.state_offline_help)
            else -> getString(R.string.state_none_help)
        }
    }

    private fun currentPlanName() = when (account.plan) {
        "tester" -> getString(R.string.plan_tester)
        "trial" -> getString(R.string.plan_trial)
        else -> account.plans.find { it.id == account.plan }?.let(::planName) ?: getString(R.string.plan_subscription)
    }

    private fun showPlans() {
        if (account.plans.isEmpty() || account.until == Account.LIFETIME || account.state == "blocked") return
        if (account.payment == "waiting" || account.payTo.isEmpty()) return
        options.section(R.string.plans)
        for (plan in account.plans) {
            options.action(planName(plan), "৳${plan.taka}  ·  $${plan.dollar}", R.drawable.ic_next) { chooseMethod(plan) }
        }
    }

    private fun planName(plan: Account.Plan) = when (plan.months) {
        0 -> getString(R.string.plan_lifetime)
        12 -> getString(R.string.plan_year)
        else -> resources.getQuantityString(R.plurals.plan_months, plan.months, plan.months)
    }

    // Paying

    private fun chooseMethod(plan: Account.Plan) {
        val methods = account.payTo.keys.toList()
        AlertDialog.Builder(this)
            .setTitle(R.string.pay_with)
            .setItems(methods.map { getString(methodName(it)) }.toTypedArray()) { _, index -> askForPayment(plan, methods[index]) }
            .show()
    }

    private fun askForPayment(plan: Account.Plan, method: String) {
        val payTo = account.payTo[method] ?: return
        val price = if (method == "paypal") "$${plan.dollar}" else "৳${plan.taka}"
        val cash = method == "cash"
        val reference = EditText(this).apply {
            setHint(R.string.transaction_id)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        }
        val builder = AlertDialog.Builder(this)
            .setTitle(getString(R.string.pay_title, price, getString(methodName(method))))
            .setMessage(payTo + "\n\n" + getString(if (cash) R.string.pay_cash_help else R.string.pay_help))
            .setPositiveButton(if (cash) R.string.paid_cash else R.string.send_payment) { _, _ ->
                act { account.pay(plan, method, reference.text.toString(), ::onAnswer) }
            }
            .setNegativeButton(R.string.cancel, null)
        if (!cash) builder.setView(padded(reference)).setNeutralButton(R.string.copy, null)
        // Set after showing, so that copying does not close the dialog.
        builder.show().getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener { copy(payTo) }
    }

    private fun methodName(method: String) = when (method) {
        "bkash" -> R.string.method_bkash
        "bank" -> R.string.method_bank
        "paypal" -> R.string.method_paypal
        else -> R.string.method_cash
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("CallShed", text))
        Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
    }

    // Shared

    private fun askToSignOut() {
        AlertDialog.Builder(this)
            .setTitle(R.string.sign_out_question)
            .setMessage(R.string.sign_out_warning)
            .setPositiveButton(R.string.sign_out) { _, _ -> account.signOut() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun refresh() = act { account.refresh(::onAnswer) }

    /** Ignores taps while the last one is still being handled. */
    private fun act(action: () -> Unit) {
        if (busy) return
        busy = true
        Toast.makeText(this, R.string.please_wait, Toast.LENGTH_SHORT).show()
        action()
    }

    private fun onAnswer(error: String?) {
        busy = false
        if (isDestroyed) return
        show()
        if (error != null) Toast.makeText(this, error.ifEmpty { getString(R.string.no_connection) }, Toast.LENGTH_LONG).show()
    }

    private fun showButton(text: Int, onClick: () -> Unit) = findViewById<TextView>(R.id.action).run {
        visibility = View.VISIBLE
        setText(text)
        setOnClickListener { onClick() }
    }

    private companion object {
        const val RECENT_MS = 10_000L
        const val WATCH_MS = 15_000L
    }
}
