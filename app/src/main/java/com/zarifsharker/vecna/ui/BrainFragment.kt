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
import androidx.activity.result.contract.ActivityResultContracts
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
import com.zarifsharker.vecna.Settings
import com.zarifsharker.vecna.runtime.EmbeddedRuntime
import com.zarifsharker.vecna.databinding.FragmentBrainBinding
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import com.zarifsharker.vecna.ui.AccountActivity
import com.zarifsharker.vecna.databinding.ItemBrainKeyBinding
import java.util.UUID
import java.util.concurrent.Executors

class BrainFragment : Fragment() {

    private var _ui: FragmentBrainBinding? = null
    private val ui get() = _ui!!
    private lateinit var store: BrainStore

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "vecna-brain").apply { isDaemon = true } }
    private val fileWorker = Executors.newSingleThreadExecutor { r -> Thread(r, "vecna-model-file").apply { isDaemon = true } }
    private val modelLoadState = mutableMapOf<String, String>()
    private val modelLoadError = mutableMapOf<String, String>()
    private val modelLoadRaw = mutableMapOf<String, String>()

    private val addModelLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        fileWorker.execute {
            val ctx = requireContext()
            val name = displayName(ctx, uri) ?: "model_${System.currentTimeMillis()}.gguf"
            val safeName = name.substringAfterLast('/').ifBlank { "model_${System.currentTimeMillis()}.gguf" }
            val dir = java.io.File(ctx.filesDir, "models").apply { mkdirs() }
            val dest = java.io.File(dir, safeName)
            try {
                if (!safeName.endsWith(".gguf", true)) {
                    throw java.io.IOException("This file is not a GGUF model.")
                }
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                } ?: throw java.io.IOException("Cannot read file")
                if (!com.zarifsharker.vecna.runtime.GgufDownloader.hasGgufHeader(dest)) {
                    dest.delete()
                    throw java.io.IOException("This file is not a GGUF model.")
                }
                activity?.runOnUiThread {
                    if (_ui == null) return@runOnUiThread
                    Toast.makeText(ctx, "Model added: $safeName", Toast.LENGTH_SHORT).show()
                    render()
                }
            } catch (e: Exception) {
                activity?.runOnUiThread {
                    if (_ui == null) return@runOnUiThread
                    Toast.makeText(ctx, "Could not add model: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        _ui = FragmentBrainBinding.inflate(inflater, container, false)
        store = BrainStore.forContext(requireContext())
        EmbeddedRuntime.get(requireContext()).attach(this)
        ui.addKey.setOnClickListener { addKey() }
        addStatusRow()
        render()
        return ui.root
    }

    private fun displayName(ctx: android.content.Context, uri: android.net.Uri): String? {
        return try {
            ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) { null }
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
            text = "Sign in with account"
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
        val addModel = Button(requireContext()).apply {
            text = "Add model file"
            setOnClickListener { addModelLauncher.launch(arrayOf("*/*")) }
        }
        val findModel = Button(requireContext()).apply {
            text = "Find a model for my phone"
            setOnClickListener { startActivity(Intent(requireContext(), ModelGuideActivity::class.java)) }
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
        val steps = TextView(requireContext()).apply {
            text = "1. Download the model file in your browser.\n2. Come back and tap Add model file."
            textSize = 12f
            setPadding(0, 8, 0, 8)
        }
        container.addView(status, 0)
        container.addView(configure, 1)
        container.addView(signOut, 2)
        container.addView(addModel, 3)
        container.addView(findModel, 4)
        container.addView(testModel, 5)
        container.addView(testResult, 6)
        container.addView(steps, 7)
        refreshStatus(status)
    }

    private fun refreshStatus(status: TextView) {
        if (!ArchiveLink.isLinked(requireContext())) {
            val working = store.all().count { it.status == BrainStatus.WORKING }
            status.text = "Archive: not linked · Brain keys working: $working"
            return
        }
        status.text = "Archive: checking… · Brain keys working: ${store.all().count { it.status == BrainStatus.WORKING }}"
        worker.execute {
            val pingErr = ArchiveLink.pingError(requireContext())
            val linkedLabel = if (pingErr.isBlank()) "linked" else pingErr
            val working = store.all().count { it.status == BrainStatus.WORKING } +
                ArchiveLink.fetchBrainKeys(requireContext()).count { it.status == "working" }
            activity?.runOnUiThread {
                if (_ui == null) return@runOnUiThread
                status.text = "Archive: $linkedLabel · Brain keys working: $working"
            }
        }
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

    private fun renderOfflineModels() {
        if (_ui == null) return
        val container = ui.root.let { root ->
            root.findViewById<LinearLayout>(R.id.offlineModelList)
        } ?: return
        container.removeAllViews()
        val settings = Settings(requireContext())
        val activeName = settings.offlineBrainModelId
        val files = offlineModelsDir().listFiles()?.filter { it.isFile && it.name.endsWith(".gguf", true) }?.sortedBy { it.name } ?: emptyList()
        if (files.isEmpty()) {
            val empty = TextView(requireContext()).apply { text = "No model file yet. Tap Find a model for my phone."; textSize = 12f }
            container.addView(empty)
            return
        }
        files.forEach { file ->
            val row = LinearLayout(requireContext()).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 8, 0, 8)
            }
            val ramBytes = file.length() + 500_000_000L
            val title = TextView(requireContext()).apply {
                text = "${file.name} · ${file.length() / 1_000_000} MB"
                textSize = 14f
            }
            val info = TextView(requireContext()).apply {
                text = "RAM needed: ~${ramBytes / 1_000_000} MB" + if (file.name == activeName) " · active brain" else ""
                textSize = 12f
            }
            val status = TextView(requireContext()).apply { textSize = 12f }
            val st = modelLoadState.getOrElse(file.name) {
                if (file.name == activeName && EmbeddedRuntime.get(requireContext()).health() == com.zarifsharker.vecna.ai.ServerHealth.State.OK) "ready" else "not loaded"
            }
            val rawError = modelLoadRaw[file.name].orEmpty()
            status.text = when (st) {
                "ready" -> "Ready · On phone · ${file.length() / 1_000_000} MB"
                "loading" -> "Loading…"
                "failed" -> "Failed: ${plainLoadError(rawError.ifBlank { modelLoadError[file.name].orEmpty() })}"
                else -> "Not loaded · On phone · ${file.length() / 1_000_000} MB"
            }
            val buttons = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL }
            val setBrainBtn = Button(requireContext()).apply {
                text = if (file.name == activeName) "Active brain" else "Load"
                isEnabled = file.name != activeName
            }
            val deleteBtn = Button(requireContext()).apply { text = "Delete" }
            val copyDetailsBtn = Button(requireContext()).apply {
                text = "Copy details"
                visibility = if (st == "failed") View.VISIBLE else View.GONE
            }
            buttons.addView(setBrainBtn)
            buttons.addView(deleteBtn)
            buttons.addView(copyDetailsBtn)
            row.addView(title)
            row.addView(info)
            row.addView(status)
            row.addView(buttons)
            container.addView(row)

            setBrainBtn.setOnClickListener {
                val am = requireContext().getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val mi = android.app.ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                if (mi.availMem < 1_000_000_000L) {
                    modelLoadState[file.name] = "failed"
                    modelLoadRaw[file.name] = "not enough free memory"
                    modelLoadError[file.name] = "This model needs more free memory. Close other apps or pick a smaller model."
                    renderOfflineModels()
                    return@setOnClickListener
                }
                if (ramBytes > 1_800_000_000L) {
                    AlertDialog.Builder(requireContext())
                        .setTitle("Heavy model")
                        .setMessage("${file.name} needs about ${ramBytes / 1_000_000} MB of RAM. It may be too heavy for this phone. Load it anyway?")
                        .setPositiveButton("Load") { _, _ -> loadOfflineBrain(file.name) }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    loadOfflineBrain(file.name)
                }
            }
            deleteBtn.setOnClickListener {
                runCatching { file.delete() }
                runCatching { java.io.File(file.path + ".ok").delete() }
                runCatching { java.io.File(file.path + ".part").delete() }
                modelLoadState.remove(file.name)
                modelLoadError.remove(file.name)
                modelLoadRaw.remove(file.name)
                if (activeName == file.name) settings.offlineBrainModelId = null
                renderOfflineModels()
            }
            copyDetailsBtn.setOnClickListener {
                val details = modelLoadRaw[file.name].orEmpty().ifBlank { modelLoadError[file.name].orEmpty() }.ifBlank { "No details." }
                val cm = requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("model error", details))
                Toast.makeText(requireContext(), "Details copied.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun loadOfflineBrain(name: String) {
        val settings = Settings(requireContext())
        val am = requireContext().getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val mi = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        if (mi.availMem < 1_000_000_000L) {
            modelLoadState[name] = "failed"
            modelLoadRaw[name] = "not enough free memory"
            modelLoadError[name] = "This model needs more free memory. Close other apps or pick a smaller model."
            renderOfflineModels()
            return
        }
        settings.offlineBrainModelId = name
        modelLoadState[name] = "loading"
        modelLoadError.remove(name)
        modelLoadRaw.remove(name)
        renderOfflineModels()
        Thread {
            val rt = EmbeddedRuntime.get(requireContext())
            rt.stop("switching model")
            val ok = rt.ensureRunning(60_000)
            activity?.runOnUiThread {
                if (_ui == null) return@runOnUiThread
                modelLoadState[name] = if (ok) "ready" else "failed"
                if (!ok) {
                    val raw = rt.status.detail.ifBlank { "could not load" }
                    modelLoadRaw[name] = raw
                    modelLoadError[name] = raw
                }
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

    private fun plainLoadError(raw: String): String {
        val t = raw.lowercase()
        return when {
            "not a gguf" in t || "bad magic" in t || "short file" in t || "not a model" in t || "wrong size" in t -> "This file is not a GGUF model."
            "quant" in t -> "This model uses a quantization this phone can't run. Try Q4_K_M."
            "memory" in t || "nomem" in t || "out of memory" in t || "cannot allocate" in t -> "This model needs more free memory. Close other apps or pick a smaller model."
            "arch" in t || "unsupported" in t || "illegal instruction" in t -> "This model was built for a different chip."
            else -> "The model file is broken. Download it again."
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        EmbeddedRuntime.get(requireContext()).detach(this)
        _ui = null
        worker.shutdownNow()
        fileWorker.shutdownNow()
    }
}