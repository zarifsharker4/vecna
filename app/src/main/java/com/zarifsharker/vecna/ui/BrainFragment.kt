package com.zarifsharker.vecna.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.content.Intent
import android.app.AlertDialog
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.ArrayAdapter
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import android.widget.Toast
import com.zarifsharker.vecna.R
import com.zarifsharker.vecna.brain.BrainDetector
import com.zarifsharker.vecna.brain.BrainKey
import com.zarifsharker.vecna.brain.ArchiveLink
import com.zarifsharker.vecna.brain.Account
import com.zarifsharker.vecna.brain.BrainStatus
import com.zarifsharker.vecna.brain.BrainStore
import com.zarifsharker.vecna.brain.OfflineModel
import com.zarifsharker.vecna.brain.OfflineModels
import com.zarifsharker.vecna.Settings
import com.zarifsharker.vecna.runtime.EmbeddedRuntime
import com.zarifsharker.vecna.runtime.GgufDownloader
import com.zarifsharker.vecna.databinding.FragmentBrainBinding
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import com.zarifsharker.vecna.ui.AccountActivity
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
    private val downloadWorker = Executors.newSingleThreadExecutor { r -> Thread(r, "vecna-offline-dl").apply { isDaemon = true } }
    private val downloaders = mutableMapOf<String, GgufDownloader>()
    private val modelLoadState = mutableMapOf<String, String>()
    private val modelLoadError = mutableMapOf<String, String>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _ui = FragmentBrainBinding.inflate(inflater, container, false)
        store = BrainStore.forContext(requireContext())
        EmbeddedRuntime.get(requireContext()).attach(this)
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
            text = "Sign in with A_ccount"
            setOnClickListener {
                startActivity(Intent(requireContext(), AccountActivity::class.java))
            }
        }
        val signOut = Button(requireContext()).apply {
            text = "Sign out"
            setOnClickListener {
                Account.signOut(requireContext())
                refreshStatus(status)
                Toast.makeText(requireContext(), "Signed out.", Toast.LENGTH_SHORT).show()
            }
        }
        val testModel = Button(requireContext()).apply { text = "Test model" }
        val testResult = TextView(requireContext()).apply { textSize = 12f }
        testModel.setOnClickListener {
            testResult.text = "Testing model…"
            Thread {
                val rt = EmbeddedRuntime.get(requireContext())
                rt.attach(this@BrainFragment)
                val ok = rt.ensureRunning(60_000)
                val reply = if (ok) {
                    runCatching {
                        val body = org.json.JSONObject()
                            .put("model", com.zarifsharker.vecna.runtime.RuntimeConfig.MODEL_NAME)
                            .put("messages", org.json.JSONArray().apply {
                                put(org.json.JSONObject().put("role", "user").put("content", "Say hello in one short sentence."))
                            })
                            .put("max_tokens", 64)
                        val request = okhttp3.Request.Builder()
                            .url("http://localhost/v1/chat/completions")
                            .post(body.toString().toRequestBody("application/json".toMediaType()))
                            .header("Authorization", "Bearer ${rt.apiKey()}")
                            .build()
                        rt.client.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) "Failed: ${response.code}"
                            else {
                                val text = response.body?.string().orEmpty()
                                org.json.JSONObject(text).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
                                    ?: "No reply"
                            }
                        }
                    }.getOrElse { "Failed: ${it.message}" }
                } else {
                    "Failed: ${rt.status.detail.ifBlank { "could not load" }}"
                }
                activity?.runOnUiThread {
                    if (_ui == null) return@runOnUiThread
                    testResult.text = reply
                }
            }.start()
        }
        container.addView(status, 0)
        container.addView(configure, 1)
        container.addView(signOut, 2)
        container.addView(testModel, 3)
        container.addView(testResult, 4)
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
        renderOfflineModels()
    }

    private fun offlineModelsDir(): java.io.File =
        java.io.File(requireContext().filesDir, "models").apply { mkdirs() }

    private fun modelFile(m: OfflineModel): java.io.File = java.io.File(offlineModelsDir(), m.fileName)

    private fun isDownloaded(m: OfflineModel): Boolean =
        GgufDownloader("https://invalid.example/", modelFile(m)).isComplete()

    private fun renderOfflineModels() {
        if (_ui == null) return
        val container = ui.root.let { root ->
            root.findViewById<LinearLayout>(R.id.offlineModelList)
        } ?: return
        container.removeAllViews()
        val settings = Settings(requireContext())
        val activeId = settings.offlineBrainModelId
        OfflineModels.ALL.forEach { m ->
            val file = modelFile(m)
            val downloaded = isDownloaded(m)
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 8, 0, 8)
            }
            val title = TextView(requireContext()).apply {
                text = "${m.name} · ${m.sizeBytes / 1_000_000} MB"
                textSize = 14f
            }
            val info = TextView(requireContext()).apply {
                text = "RAM needed: ~${m.ramBytes / 1_000_000} MB" + if (m.id == activeId) " · active brain" else ""
                textSize = 12f
            }
            val desc = TextView(requireContext()).apply {
                text = m.description
                textSize = 12f
            }
            val progress = android.widget.ProgressBar(requireContext(), null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                visibility = View.GONE
            }
            val status = TextView(requireContext()).apply { textSize = 12f }
            val buttons = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
            val downloadBtn = Button(requireContext()).apply { text = if (downloaded) "Downloaded" else "Download" }
            val pauseBtn = Button(requireContext()).apply { text = "Pause"; visibility = View.GONE }
            val cancelBtn = Button(requireContext()).apply { text = "Cancel"; visibility = View.GONE }
            val deleteBtn = Button(requireContext()).apply { text = "Delete"; visibility = if (downloaded) View.VISIBLE else View.GONE }
            val setBrainBtn = Button(requireContext()).apply {
                text = if (m.id == activeId) "Active brain" else "Use as brain"
                isEnabled = downloaded && m.id != activeId
                visibility = if (downloaded) View.VISIBLE else View.GONE
            }
            buttons.addView(downloadBtn)
            buttons.addView(pauseBtn)
            buttons.addView(cancelBtn)
            buttons.addView(deleteBtn)
            buttons.addView(setBrainBtn)
            row.addView(title)
            row.addView(info)
            row.addView(desc)
            row.addView(progress)
            row.addView(status)
            row.addView(buttons)
            container.addView(row)

            // state for downloaded models
            if (downloaded) {
                val st = modelLoadState.getOrElse(m.id) {
                    if (m.id == activeId && EmbeddedRuntime.get(requireContext()).health() == com.zarifsharker.vecna.ai.ServerHealth.State.OK) "ready" else "not loaded"
                }
                status.text = when (st) {
                    "ready" -> "Ready · On phone · ${file.length() / 1_000_000} MB"
                    "loading" -> "Loading…"
                    "failed" -> "Failed: ${modelLoadError[m.id].orEmpty().ifBlank { "could not load" }}"
                    else -> "Not loaded · On phone · ${file.length() / 1_000_000} MB"
                }
                downloadBtn.isEnabled = false
            }

            downloadBtn.setOnClickListener {
                if (isDownloaded(m)) return@setOnClickListener
                val d = GgufDownloader(m.url, file)
                downloaders[m.id] = d
                progress.visibility = View.VISIBLE
                pauseBtn.visibility = View.VISIBLE
                cancelBtn.visibility = View.VISIBLE
                downloadBtn.isEnabled = false
                status.text = "Downloading…"
                downloadWorker.execute {
                    val result = d.download(
                        onProgress = { done, total ->
                            val pct = if (total > 0) (done * 100 / total).toInt() else 0
                            activity?.runOnUiThread {
                                if (_ui == null) return@runOnUiThread
                                progress.progress = pct
                                status.text = "Downloading… $pct%"
                            }
                        },
                        onPhase = { p -> activity?.runOnUiThread { if (_ui != null) status.text = p } },
                    )
                    activity?.runOnUiThread {
                        if (_ui == null) return@runOnUiThread
                        when (result) {
                            is GgufDownloader.Result.Ok -> {
                                progress.visibility = View.GONE
                                pauseBtn.visibility = View.GONE
                                cancelBtn.visibility = View.GONE
                                deleteBtn.visibility = View.VISIBLE
                                downloadBtn.text = "Downloaded"
                                modelLoadState[m.id] = "not loaded"
                                status.text = "Not loaded · On phone · ${file.length() / 1_000_000} MB"
                            }
                            GgufDownloader.Result.Cancelled -> {
                                progress.visibility = View.GONE
                                pauseBtn.visibility = View.GONE
                                cancelBtn.visibility = View.GONE
                                downloadBtn.isEnabled = true
                                status.text = "Paused. Tap Download to resume."
                            }
                            is GgufDownloader.Result.Failed -> {
                                progress.visibility = View.GONE
                                pauseBtn.visibility = View.GONE
                                cancelBtn.visibility = View.GONE
                                downloadBtn.isEnabled = true
                                status.text = result.reason
                            }
                        }
                        renderOfflineModels()
                    }
                }
            }
            pauseBtn.setOnClickListener { /* pause not fully supported; cancel instead */ }
            cancelBtn.setOnClickListener {
                downloaders[m.id]?.cancel()
            }
            deleteBtn.setOnClickListener {
                runCatching { file.delete() }
                runCatching { java.io.File(file.path + ".ok").delete() }
                runCatching { java.io.File(file.path + ".part").delete() }
                modelLoadState.remove(m.id)
                if (activeId == m.id) settings.offlineBrainModelId = null
                renderOfflineModels()
            }
            setBrainBtn.setOnClickListener {
                if (m.ramBytes > 1_800_000_000L) {
                    AlertDialog.Builder(requireContext())
                        .setTitle("Heavy model")
                        .setMessage("${m.name} needs about ${m.ramBytes / 1_000_000} MB of RAM. It may be too heavy for this phone. Load it anyway?")
                        .setPositiveButton("Load") { _, _ -> loadOfflineBrain(m) }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    loadOfflineBrain(m)
                }
            }
        }
    }

    private fun loadOfflineBrain(m: OfflineModel) {
        val settings = Settings(requireContext())
        settings.offlineBrainModelId = m.id
        modelLoadState[m.id] = "loading"
        modelLoadError.remove(m.id)
        renderOfflineModels()
        Thread {
            val rt = EmbeddedRuntime.get(requireContext())
            rt.stop("switching model")
            val ok = rt.ensureRunning(60_000)
            activity?.runOnUiThread {
                if (_ui == null) return@runOnUiThread
                modelLoadState[m.id] = if (ok) "ready" else "failed"
                if (!ok) modelLoadError[m.id] = (rt.status.detail.ifBlank { "could not load" }) + " Try Llama 3.2 1B Instruct."
                renderOfflineModels()
            }
        }.start()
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
        EmbeddedRuntime.get(requireContext()).detach(this)
        _ui = null
        worker.shutdownNow()
        downloadWorker.shutdownNow()
    }
}
