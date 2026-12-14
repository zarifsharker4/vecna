package com.zarifsharker.vecna.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.zarifsharker.vecna.R
import com.zarifsharker.vecna.brain.Account
import com.zarifsharker.vecna.brain.ArchiveLink
import com.zarifsharker.vecna.databinding.ActivityAccountBinding
import com.zarifsharker.vecna.ui.ProfilePicture
import java.util.concurrent.Executors

class AccountActivity : AppCompatActivity() {

    private lateinit var ui: ActivityAccountBinding
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "vecna-account").apply { isDaemon = true } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityAccountBinding.inflate(layoutInflater)
        setContentView(ui.root)
        ui.root.padForSystemBars()
        val bmp = ProfilePicture.load(this)
        ui.accountAvatar.setImageBitmap(bmp)

        ui.noAccountText.setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://thearchiveapp.vercel.app")))
        }

        ui.signInButton.setOnClickListener { signIn() }
        ui.signOutButton.setOnClickListener { signOut() }

        refresh()
    }

    private fun refresh() {
        val linked = ArchiveLink.isLinked(this)
        ui.signOutButton.visibility = if (linked) View.VISIBLE else View.GONE
        if (linked) {
            ui.errorText.visibility = View.GONE
        }
    }

    private fun signIn() {
        val email = ui.emailField.text?.toString()?.trim().orEmpty()
        val pin = ui.pinField.text?.toString()?.trim().orEmpty()
        if (email.isBlank() || !email.contains("@")) {
            ui.emailLayout.error = "Enter your email."
            return
        }
        ui.emailLayout.error = null
        if (pin.length != 6 || pin.any { !it.isDigit() }) {
            ui.pinLayout.error = "Enter the six-digit PIN."
            return
        }
        ui.pinLayout.error = null

        setBusy(true)
        worker.execute {
            val result = Account.signIn(this@AccountActivity, email, pin)
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                setBusy(false)
                if (result.ok) {
                    ui.errorText.visibility = View.GONE
                    Toast.makeText(this@AccountActivity, "Signed in.", Toast.LENGTH_SHORT).show()
                    refresh()
                    // Return to the previous screen if we were launched as a gate.
                    if (intent.getBooleanExtra(EXTRA_GATE, false)) {
                        startActivity(Intent(this@AccountActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }
                } else {
                    ui.errorText.text = result.message
                    ui.errorText.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun signOut() {
        setBusy(true)
        worker.execute {
            Account.signOut(this@AccountActivity)
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                setBusy(false)
                ui.pinField.text?.clear()
                ui.errorText.visibility = View.GONE
                refresh()
                Toast.makeText(this@AccountActivity, "Signed out.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        ui.progress.visibility = if (busy) View.VISIBLE else View.GONE
        ui.signInButton.isEnabled = !busy
        ui.emailField.isEnabled = !busy
        ui.pinField.isEnabled = !busy
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdownNow()
    }

    companion object {
        const val EXTRA_GATE = "gate"
    }
}