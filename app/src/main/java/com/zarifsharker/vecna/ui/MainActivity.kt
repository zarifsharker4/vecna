package com.zarifsharker.vecna.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import com.zarifsharker.vecna.R
import com.zarifsharker.vecna.Settings
import com.zarifsharker.vecna.databinding.ActivityMainBinding

/** Home / Models / Settings, switched with the bottom bar. */
class MainActivity : AppCompatActivity() {

    private lateinit var ui: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = Settings(this)
        if (!settings.onboarded) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        // If an A_ccount token is stored, check it on open; drop it and ask to sign in again if invalid.
        if (com.zarifsharker.vecna.brain.ArchiveLink.isLinked(this)) {
            Thread {
                val ok = com.zarifsharker.vecna.brain.Account.verify(this)
                runOnUiThread {
                    if (!ok && !isFinishing) {
                        // Keep the saved token; let the user sign in again without wiping it.
                        startActivity(Intent(this, AccountActivity::class.java).putExtra(AccountActivity.EXTRA_GATE, true))
                        finish()
                    }
                }
            }.start()
        }
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)
        ui.root.padForSystemBars()
        val nav = ui.nav as com.google.android.material.navigation.NavigationBarView
        // The root already keeps clear of the navigation bar, so the bottom bar mustn't add its own padding.
        ViewCompat.setOnApplyWindowInsetsListener(nav) { _, insets -> insets }
        nav.setOnItemSelectedListener { item ->
            show(
                when (item.itemId) {
                    R.id.nav_chat -> ChatFragment()
                    R.id.nav_brain -> BrainFragment()
                    R.id.nav_settings -> SettingsFragment()
                    else -> HomeFragment()
                }
            )
            true
        }
        if (savedInstanceState == null) {
            nav.selectedItemId = intent.getIntExtra(EXTRA_TAB, R.id.nav_home)
            // Ask for anything Android lets an app request directly, every time it's missing.
            if (!Setup.isDone(this, Setup.Item.MICROPHONE)) requestPermissions(Setup.PERMISSIONS, 1)
        }
    }

    fun goTo(tabId: Int) { (ui.nav as com.google.android.material.navigation.NavigationBarView).selectedItemId = tabId }

    private fun show(fragment: Fragment) {
        supportFragmentManager.beginTransaction().replace(R.id.pages, fragment).commit()
    }

    companion object {
        const val EXTRA_TAB = "tab"
    }
}
