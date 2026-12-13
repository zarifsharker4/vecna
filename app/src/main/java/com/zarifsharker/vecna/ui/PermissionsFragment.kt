package com.zarifsharker.vecna.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.zarifsharker.vecna.R
import com.zarifsharker.vecna.brain.ArchiveLink
import com.zarifsharker.vecna.brain.CapabilityResult
import java.util.concurrent.Executors

/** Lists Vecna's outside-world capabilities and lets the user ask The Archive for permission. */
class PermissionsFragment : Fragment() {

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "vecna-perm").apply { isDaemon = true } }

    private val capabilities = listOf(
        "notes.read" to "Read your notes.",
        "notes.write" to "Write or update a note.",
        "email.draft" to "Draft an email for you to review.",
        "email.send" to "Send an email on your behalf.",
        "phone.button" to "Press a button on the phone.",
        "freebuff.command" to "Send a command to Freebuff.",
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val scroll = ScrollView(requireContext())
        val root = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        val title = TextView(requireContext()).apply {
            text = "Permissions"
            textSize = 22f
        }
        root.addView(title)
        val intro = TextView(requireContext()).apply {
            text = "Each capability that touches the outside world asks The Archive first. The Dungeon Master allows or denies it."
            setPadding(0, 12, 0, 24)
        }
        root.addView(intro)

        capabilities.forEach { (cap, desc) ->
            val card = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(24, 24, 24, 24)
            }
            val name = TextView(requireContext()).apply { text = cap; textSize = 14f }
            card.addView(name)
            val d = TextView(requireContext()).apply { text = desc; textSize = 12f }
            card.addView(d)
            val status = TextView(requireContext()).apply {
                text = "Not requested"
                textSize = 12f
                setPadding(0, 8, 0, 8)
            }
            card.addView(status)
            val btn = Button(requireContext()).apply { text = "Request" }
            btn.setOnClickListener {
                btn.isEnabled = false
                status.text = "Asking The Archive…"
                worker.execute {
                    val result = ArchiveLink.requestCapability(requireContext(), cap, desc)
                    activity?.runOnUiThread {
                        when (result) {
                            is CapabilityResult.Granted -> status.text = "Granted"
                            is CapabilityResult.Pending -> {
                                status.text = "Waiting for the Dungeon Master…"
                                poll(result.approvalId, status, btn)
                            }
                            is CapabilityResult.Denied -> status.text = "Denied: ${result.reason}"
                            is CapabilityResult.Error -> status.text = "Error: ${result.reason}"
                        }
                        btn.isEnabled = true
                    }
                }
            }
            card.addView(btn)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 24) }
            root.addView(card, params)
        }
        scroll.addView(root)
        return scroll
    }

    private fun poll(approvalId: String, status: TextView, btn: Button) {
        worker.execute {
            var state = "pending"
            while (state == "pending") {
                Thread.sleep(2000)
                state = ArchiveLink.pollApproval(requireContext(), approvalId)
                activity?.runOnUiThread { status.text = "Status: $state" }
            }
            activity?.runOnUiThread { btn.isEnabled = true }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        worker.shutdownNow()
    }
}
