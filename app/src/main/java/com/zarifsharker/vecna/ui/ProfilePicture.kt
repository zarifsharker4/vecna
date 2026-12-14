package com.zarifsharker.vecna.ui

import android.content.Context
import android.graphics.Bitmap
import com.zarifsharker.vecna.R
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream

/** Stores the profile photo in the app's own storage as a compressed JPEG (max 512x512). */
object ProfilePicture {

    private const val FILE_NAME = "profile.jpg"
    private const val MAX_SIDE = 512
    private const val QUALITY = 85

    fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun hasPhoto(context: Context): Boolean = file(context).exists() && file(context).length() > 0

    fun load(context: Context): Bitmap? {
        val f = file(context)
        if (f.exists()) {
            runCatching { BitmapFactory.decodeFile(f.absolutePath) }?.getOrNull()?.let { return it }
        }
        // Fall back to Zarif's own picture so an avatar is never blank.
        return runCatching { BitmapFactory.decodeResource(context.resources, R.drawable.vecna_avatar) }.getOrNull()
    }

    /** Resizes to fit within MAX_SIDE and saves as JPEG. Returns true on success. */
    fun save(context: Context, source: Bitmap): Boolean {
        return try {
            val scaled = scaleDown(source, MAX_SIDE)
            FileOutputStream(file(context)).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
                out.flush()
            }
            if (scaled !== source) scaled.recycle()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun remove(context: Context) {
        runCatching { file(context).delete() }
    }

    private fun scaleDown(src: Bitmap, maxSide: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxSide && h <= maxSide) return src
        val ratio = maxSide.toFloat() / maxOf(w, h)
        val nw = (w * ratio).toInt().coerceAtLeast(1)
        val nh = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, nw, nh, true)
    }
}
