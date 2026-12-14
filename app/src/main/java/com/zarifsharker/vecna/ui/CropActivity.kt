package com.zarifsharker.vecna.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.zarifsharker.vecna.R
import java.io.InputStream

class CropActivity : AppCompatActivity() {

    private lateinit var preview: ImageView
    private var bitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_crop)
        preview = findViewById(R.id.cropPreview)
        val saveBtn = findViewById<Button>(R.id.cropSave)
        val cancelBtn = findViewById<Button>(R.id.cropCancel)

        val uriStr = intent.getStringExtra(EXTRA_URI).orEmpty()
        if (uriStr.isBlank()) { finish(); return }
        try {
            contentResolver.openInputStream(Uri.parse(uriStr))?.use { stream: InputStream ->
                bitmap = BitmapFactory.decodeStream(stream)
            }
        } catch (_: Exception) {
            bitmap = null
        }
        val bmp = bitmap
        if (bmp == null) {
            Toast.makeText(this, "Could not load photo.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        // Square center crop preview.
        preview.setImageBitmap(centerCropSquare(bmp))

        saveBtn.setOnClickListener {
            val src = bitmap ?: return@setOnClickListener
            val square = centerCropSquare(src)
            if (ProfilePicture.save(this, square)) {
                Toast.makeText(this, "Photo saved.", Toast.LENGTH_SHORT).show()
                setResult(RESULT_OK)
                finish()
            } else {
                Toast.makeText(this, "Could not save photo.", Toast.LENGTH_SHORT).show()
            }
        }
        cancelBtn.setOnClickListener { finish() }
    }

    override fun onDestroy() {
        super.onDestroy()
        bitmap?.recycle()
    }

    private fun centerCropSquare(src: Bitmap): Bitmap {
        val side = minOf(src.width, src.height)
        val x = (src.width - side) / 2
        val y = (src.height - side) / 2
        return Bitmap.createBitmap(src, x, y, side, side)
    }

    companion object {
        const val EXTRA_URI = "uri"
    }
}
