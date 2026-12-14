package com.zarifsharker.vecna.ui

import android.app.ActivityManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.StatFs
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.zarifsharker.vecna.R

class ModelGuideActivity : AppCompatActivity() {

    data class ModelRec(
        val name: String,
        val size: String,
        val ram: String,
        val goodAt: String,
        val page: String,
        val file: String,
    )

    private val weak = listOf(
        ModelRec("Llama 3.2 1B Instruct", "0.8 GB", "1.1 GB", "Short answers, simple tasks", "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF", "Llama-3.2-1B-Instruct-Q4_K_M.gguf"),
        ModelRec("SmolLM2 1.7B Instruct", "1.0 GB", "1.3 GB", "Tiny and quick", "https://huggingface.co/bartowski/SmolLM2-1.7B-Instruct-GGUF", "SmolLM2-1.7B-Instruct-Q4_K_M.gguf"),
    )
    private val mid = listOf(
        ModelRec("Qwen 2.5 1.5B Instruct", "1.1 GB", "1.5 GB", "General chat", "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF", "qwen2.5-1.5b-instruct-q4_k_m.gguf"),
        ModelRec("Gemma 2 2B Instruct", "1.6 GB", "2.1 GB", "Stronger, a bit slower", "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF", "gemma-2-2b-it-Q4_K_M.gguf"),
    )
    private val high = listOf(
        ModelRec("Qwen 2.5 3B Instruct", "2.0 GB", "2.5 GB", "Better reasoning", "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF", "qwen2.5-3b-instruct-q4_k_m.gguf"),
        ModelRec("Llama 3.2 3B Instruct", "2.0 GB", "2.5 GB", "Good all-rounder", "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF", "Llama-3.2-3B-Instruct-Q4_K_M.gguf"),
    )
    private val pc = listOf(
        ModelRec("Qwen 2.5 7B Instruct", "4.7 GB", "6.0 GB", "Strong, for a PC", "https://huggingface.co/Qwen/Qwen2.5-7B-Instruct-GGUF", "qwen2.5-7b-instruct-q4_k_m.gguf"),
        ModelRec("Llama 3.1 8B Instruct", "4.9 GB", "6.5 GB", "Strong, for a PC", "https://huggingface.co/bartowski/Meta-Llama-3.1-8B-Instruct-GGUF", "Meta-Llama-3.1-8B-Instruct-Q4_K_M.gguf"),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        scroll.addView(root)
        setContentView(scroll)

        // Device values
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val totalRam = mi.totalMem
        val freeRam = mi.availMem
        val cores = Runtime.getRuntime().availableProcessors()
        val stat = StatFs(filesDir.absolutePath)
        val freeStorage = stat.availableBytes
        val androidVersion = android.os.Build.VERSION.RELEASE
        val cpuType = if (android.os.Build.SUPPORTED_ABIS.contains("arm64-v8a")) "arm64" else "32-bit"

        root.addView(TextView(this).apply { text = "Find a model for my phone"; textSize = 20f })
        root.addView(TextView(this).apply {
            text = "Phone: ${totalRam / 1_000_000_000L} GB RAM total, ${freeRam / 1_000_000_000L} GB free · $cores cores · ${freeStorage / 1_000_000_000L} GB free storage · Android $androidVersion · $cpuType"
            textSize = 12f
            setPadding(0, 8, 0, 16)
        })

        val tooWeak = totalRam < 2_000_000_000L || cpuType != "arm64"
        if (tooWeak) {
            root.addView(TextView(this).apply {
                text = "This phone is too weak for any model. Use the Archive connection instead."
                textSize = 14f
                setPadding(0, 8, 0, 16)
            })
            val btn = Button(this).apply { text = "Open Archive sign-in" }
            btn.setOnClickListener { startActivity(Intent(this, AccountActivity::class.java)) }
            root.addView(btn)
            return
        }

        val recs = when {
            totalRam <= 3_000_000_000L -> weak
            totalRam <= 6_000_000_000L -> mid
            else -> high
        }
        root.addView(TextView(this).apply { text = "Recommended for this phone (1 to 3 models):"; textSize = 14f; setPadding(0, 8, 0, 8) })
        recs.forEach { m ->
            root.addView(TextView(this).apply { text = "${m.name} — ${m.size} file, ${m.ram} RAM. ${m.goodAt}."; textSize = 13f; setPadding(0, 4, 0, 4) })
            root.addView(TextView(this).apply { text = "This phone can run a small model. The bigger one will be slow or will close."; textSize = 11f; setPadding(0, 0, 0, 4) })
        }

        fun section(title: String, models: List<ModelRec>) {
            root.addView(TextView(this).apply { text = title; textSize = 16f; setPadding(0, 16, 0, 8) })
            models.forEach { m ->
                root.addView(TextView(this).apply { text = "${m.name}"; textSize = 14f; setPadding(0, 4, 0, 0) })
                root.addView(TextView(this).apply { text = "File size: ${m.size} · RAM needed: ${m.ram} · Good at: ${m.goodAt}"; textSize = 12f })
                val link = Button(this).apply { text = "Open on Hugging Face" }
                link.setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.page))) }
                root.addView(link)
                root.addView(TextView(this).apply { text = "File to download: ${m.file}"; textSize = 12f; setPadding(0, 0, 0, 4) })
                root.addView(TextView(this).apply { text = "1. Download the model file in your browser. 2. Come back and tap Add model file."; textSize = 11f; setPadding(0, 0, 0, 8) })
            }
        }

        section("3 GB RAM or less", weak)
        section("4 to 6 GB RAM", mid)
        section("8 GB RAM or more", high)
        section("PC or emulator", pc)
    }
}
