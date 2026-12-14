package com.zarifsharker.vecna.ui

import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.StatFs
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.zarifsharker.vecna.R

class ModelGuideActivity : AppCompatActivity() {

    data class ModelRec(
        val name: String,
        val fileMb: Int,
        val ramMb: Int,
        val goodAt: String,
        val repoUrl: String,
        val primaryFile: String,
        val fallbackFile: String,
    ) {
        val sizeText: String get() = "$fileMb MB"
        val ramText: String get() = "$ramMb MB"
    }

    // Verified against the Hugging Face repositories on 2026-12-14. Only single-file GGUF rows are kept.
    private val qwen05 = ModelRec(
        "Qwen2.5 0.5B Instruct", 491, 991, "Very small, fast on a weak phone",
        "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF",
        "qwen2.5-0.5b-instruct-q4_k_m.gguf",
        "qwen2.5-0.5b-instruct-q4_0.gguf",
    )
    private val llama1b = ModelRec(
        "Llama 3.2 1B Instruct", 808, 1308, "Short answers, simple tasks",
        "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF",
        "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
        "Llama-3.2-1B-Instruct-Q4_K_S.gguf",
    )
    private val smol2 = ModelRec(
        "SmolLM2 1.7B Instruct", 1056, 1556, "Tiny and quick",
        "https://huggingface.co/bartowski/SmolLM2-1.7B-Instruct-GGUF",
        "SmolLM2-1.7B-Instruct-Q4_K_M.gguf",
        "SmolLM2-1.7B-Instruct-Q4_K_S.gguf",
    )
    private val qwen15 = ModelRec(
        "Qwen 2.5 1.5B Instruct", 1117, 1617, "General chat",
        "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF",
        "qwen2.5-1.5b-instruct-q4_k_m.gguf",
        "qwen2.5-1.5b-instruct-q4_0.gguf",
    )
    private val gemma2 = ModelRec(
        "Gemma 2 2B Instruct", 1709, 2209, "Stronger, a bit slower",
        "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF",
        "gemma-2-2b-it-Q4_K_M.gguf",
        "gemma-2-2b-it-Q4_K_S.gguf",
    )
    private val qwen3 = ModelRec(
        "Qwen 2.5 3B Instruct", 2105, 2605, "Better reasoning",
        "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF",
        "qwen2.5-3b-instruct-q4_k_m.gguf",
        "qwen2.5-3b-instruct-q4_0.gguf",
    )
    private val llama3 = ModelRec(
        "Llama 3.2 3B Instruct", 2019, 2519, "Good all-rounder",
        "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF",
        "Llama-3.2-3B-Instruct-Q4_K_M.gguf",
        "Llama-3.2-3B-Instruct-Q4_K_S.gguf",
    )
    private val llama8 = ModelRec(
        "Llama 3.1 8B Instruct", 4921, 5421, "Strong, for a PC",
        "https://huggingface.co/bartowski/Meta-Llama-3.1-8B-Instruct-GGUF",
        "Meta-Llama-3.1-8B-Instruct-Q4_K_M.gguf",
        "Meta-Llama-3.1-8B-Instruct-Q4_K_S.gguf",
    )

    private val weak = listOf(qwen05)
    private val mid = listOf(llama1b, smol2, qwen15, gemma2)
    private val high = listOf(qwen3, llama3)
    private val pc = listOf(llama8)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        scroll.addView(root)
        setContentView(scroll)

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
            text = "Phone: ${totalRam / 1_000_000_000L} GB RAM total, ${freeRam / 1_000_000} MB free · $cores cores · ${freeStorage / 1_000_000_000L} GB free storage · Android $androidVersion · $cpuType"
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

        val recommended = when {
            totalRam <= 3_000_000_000L -> "Qwen2.5 0.5B Instruct"
            totalRam <= 6_000_000_000L -> "Qwen2.5 0.5B Instruct and Llama 3.2 1B Instruct"
            else -> "Qwen 2.5 3B Instruct or Llama 3.2 3B Instruct"
        }
        root.addView(TextView(this).apply {
            text = "Recommended for this phone: $recommended."
            textSize = 14f
            setPadding(0, 8, 0, 16)
        })

        fun section(title: String, models: List<ModelRec>) {
            root.addView(TextView(this).apply { text = title; textSize = 16f; setPadding(0, 16, 0, 8) })
            models.forEach { m ->
                root.addView(TextView(this).apply { text = m.name; textSize = 14f; setPadding(0, 8, 0, 0) })
                root.addView(TextView(this).apply {
                    text = "File size: ${m.sizeText} · RAM needed: ${m.ramText} · Good at: ${m.goodAt}"
                    textSize = 12f
                })
                val open = Button(this).apply { text = "Open" }
                open.setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.repoUrl))) }
                root.addView(open)
                val copy = Button(this).apply { text = "Copy file name" }
                copy.setOnClickListener {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("model file name", m.primaryFile))
                    Toast.makeText(this, "Copied: ${m.primaryFile}", Toast.LENGTH_SHORT).show()
                }
                root.addView(copy)
                root.addView(TextView(this).apply {
                    text = "File to download: ${m.primaryFile} (or ${m.fallbackFile})"
                    textSize = 12f
                    setPadding(0, 4, 0, 0)
                })
                root.addView(TextView(this).apply {
                    text = "Tap Files, find the .gguf file, then use Add model file."
                    textSize = 11f
                    setPadding(0, 0, 0, 8)
                })
            }
        }

        section("3 GB RAM or less", weak)
        section("4 to 6 GB RAM", mid)
        section("8 GB RAM or more", high)
        section("PC or emulator", pc)
    }
}
