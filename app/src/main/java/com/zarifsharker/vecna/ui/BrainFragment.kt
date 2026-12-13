package com.zarifsharker.vecna.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.app.AlertDialog
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.ArrayAdapter
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.zarifsharker.vecna.R
import com.zarifsharker.vecna.brain.BrainDetector
import com.zarifsharker.vecna.brain.BrainKey
import com.zarifsharker.vecna.brain.ArchiveLink
import com.zarifsharker.vecna.brain.BrainStatus
import com.zarifsharker.vecna.brain.BrainStore
import com.zarifsharker.vecna.databinding.FragmentBrainBinding
import com.zarifsharker.vecna.databinding.ItemBrainKeyBinding
import java.util.UUID
import java.util.concurrent.Executors

/**
 * The Brain screen: paste a key, the provider is found automatically, and every saved key is listed with its status,
 * its model and a delete button. The key is sealed by the Keystore before it is stored and is never logged.
 */
class BrainFragment : Fragment() {

    private var _ui: FragmentBrainBinding? = null
    private val ui get() = _ui!!
    private lateinit var store: BrainStore

    /** Detection is a network call, so it runs off the main thread. One at a time keeps the list in order. */
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "vecna-brain").apply { isDaemon = true } }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _ui = FragmentBrainBinding.inflate(inflater, container, false)
        store = BrainStore.forContext(requireContext())
        ui.addKey.setOnClickListener { addKey() }
        addStatusRow()
        render()
        return ui.root
    }

    private fun addKey() {
        val key = ui.keyField.text?.toString()?.trim().orEmpty()
        if (key.length < 8) {
            ui.keyLayout.error = getString(R.string.brain_key_short)
            return
        }
        ui.keyLayout.error = null
        setBusy(true)
        worker.execute {
            val result = BrainDetector().detect(key)
            activity?.runOnUiThread {
                if (_ui == null) return@runOnUiThread
                setBusy(false)
                when (result) {
                    is BrainDetector.Result.Detected -> {
                        store.save(
                            BrainKey(
                                id = UUID.randomUUID().toString(),
                                key = key,
                                providerId = result.provider.id,
                                providerLabel = result.provider.label,
                                model = result.model,
                                models = result.models,
                                status = BrainStatus.WORKING,
                            )
                        )
                        ui.keyField.text?.clear()
                        ui.statusText.text = getString(R.string.brain_added, result.provider.label)
                        render()
                    }

                    is BrainDetector.Result.Rejected -> ui.statusText.text = result.reason
                }
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        ui.progress.visibility = if (busy) View.VISIBLE else View.GONE
        ui.addKey.isEnabled = !busy
        ui.keyField.isEnabled = !busy
        if (busy) ui.statusText.setText(R.string.brain_checking)
    }


    private fun addStatusRow() {
        val scroll = ui.root as? ScrollView ?: return
        val container = scroll.getChildAt(0) as? LinearLayout ?: return
        val status = TextView(requireContext()).apply {
            id = View.generateViewId()
            textSize = 12f
            setPadding(0, 0, 0, 8)
        }
        val configure = Button(requireContext()).apply {
            text = "Link Archive"
            setOnClickListener { showLinkDialog(status) }
        }
        container.addView(status, 0)
        container.addView(configure, 1)
        refreshStatus(status)
    }

    private fun refreshStatus(status: TextView) {
        val linked = ArchiveLink.isLinked(requireContext())
        val working = store.all().count { it.status == BrainStatus.WORKING } +
            ArchiveLink.fetchBrainKeys(requireContext()).count { it.status == "working" }
        status.text = "Archive: ${if (linked) "linked" else "not linked"} · Brain keys working: $working"
    }

    private fun showLinkDialog(status: TextView) {
        val view = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 0) }
        val endpointField = EditText(requireContext()).apply { hint = "https://...convex.site or .cloud" }
        val tokenField = EditText(requireContext()).apply { hint = "vc_..." }
        view.addView(TextView(requireContext()).apply { text = "Archive endpoint URL" })
        view.addView(endpointField)
        view.addView(TextView(requireContext()).apply { text = "Link token" })
        view.addView(tokenField)
        endpointField.setText(ArchiveLink.endpoint(requireContext()))
        tokenField.setText(ArchiveLink.token(requireContext()))
        AlertDialog.Builder(requireContext())
            .setTitle("Link The Archive")
            .setView(view)
            .setPositiveButton("Save") { _, _ ->
                ArchiveLink.save(requireContext(), endpointField.text.toString(), tokenField.text.toString())
                refreshStatus(status)
            }
            .setNegativeButton("Clear") { _, _ ->
                ArchiveLink.clear(requireContext())
                refreshStatus(status)
            }
            .setNeutralButton("Cancel", null)
            .show()
    }

    private fun render() {
        if (_ui == null) return
        val keys = store.all()
        ui.empty.visibility = if (keys.isEmpty()) View.VISIBLE else View.GONE
        ui.keyList.removeAllViews()
        keys.forEach { key -> ui.keyList.addView(row(key)) }
    }

    private fun row(key: BrainKey): View {
        val row = ItemBrainKeyBinding.inflate(layoutInflater, ui.keyList, false)
        row.masked.text = key.masked
        row.providerLabel.text = key.providerLabel
        row.status.setText(
            when (key.status) {
                BrainStatus.WORKING -> R.string.brain_status_working
                BrainStatus.FAILED -> R.string.brain_status_failed
                BrainStatus.UNTESTED -> R.string.brain_status_untested
            }
        )
        row.status.setTextColor(
            ContextCompat.getColor(
                requireContext(),
                when (key.status) {
                    BrainStatus.WORKING -> R.color.accent
                    BrainStatus.FAILED -> R.color.danger
                    BrainStatus.UNTESTED -> R.color.text_dim
                },
            )
        )
        row.reason.text = key.reason
        row.reason.visibility = if (key.reason.isBlank()) View.GONE else View.VISIBLE

        // The model can be changed here; the saved provider stays as detected.
        row.model.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1, key.models))
        row.model.setText(key.model, false)
        row.model.setOnItemClickListener { _, _, position, _ ->
            key.models.getOrNull(position)?.let { model ->
                store.setModel(key.id, model)
                ui.statusText.text = getString(R.string.brain_added, "${key.providerLabel} · $model")
            }
        }
        row.delete.setOnClickListener {
            store.delete(key.id)
            render()
        }
        return row.root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _ui = null
        worker.shutdownNow()
    }
}
