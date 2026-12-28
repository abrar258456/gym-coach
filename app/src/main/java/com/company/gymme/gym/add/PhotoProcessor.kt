package com.company.gymme.gym.add

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import javax.inject.Inject

/** Shrinks a camera photo to at most [MAX_SIDE] px on the long side, upright, as a JPEG. */
open class PhotoProcessor @Inject constructor() {
    /** Writes the processed photo to [target] and deletes [source]. */
    open fun process(source: File, target: File) {
        val orientation = ExifInterface(source.absolutePath)
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Not an image" }

        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
        val decoded = BitmapFactory.decodeFile(source.absolutePath, opts) ?: error("Could not decode photo")

        val (rotation, flipX) = orientationOps(orientation)
        val swap = rotation == 90f || rotation == 270f
        val (tw, _) = targetSize(bounds.outWidth, bounds.outHeight, swap)
        val rotatedW = if (swap) decoded.height else decoded.width
        val scale = tw.toFloat() / rotatedW
        val matrix = buildMatrix(rotation, flipX, scale)
        var out: Bitmap? = null
        try {
            val result = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            out = result
            val ok = target.outputStream().use { result.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            check(ok) { "Could not encode photo" }
        } catch (e: Throwable) {
            target.delete()
            throw e
        } finally {
            if (out != null && out !== decoded) out.recycle()
            decoded.recycle()
        }
        source.delete()
    }

    companion object {
        /** Rotate first, then mirror (same order as Glide / AOSP), then scale. */
        fun buildMatrix(rotation: Float, flipX: Boolean, scale: Float): Matrix = Matrix().apply {
            setRotate(rotation)
            if (flipX) postScale(-1f, 1f)
            postScale(scale, scale)
        }

        /** EXIF orientation -> (clockwise rotation in degrees, then mirror horizontally). */
        fun orientationOps(orientation: Int): Pair<Float, Boolean> = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f to false
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f to false
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f to false
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> 0f to true
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> 180f to true
            ExifInterface.ORIENTATION_TRANSPOSE -> 90f to true
            ExifInterface.ORIENTATION_TRANSVERSE -> 270f to true
            else -> 0f to false
        }

        const val MAX_SIDE = 1600
        const val QUALITY = 85

        /** Final (width, height) after rotation ([swap] = quarter turn) and scaling the long side to [MAX_SIDE] at most. */
        fun targetSize(w: Int, h: Int, swap: Boolean): Pair<Int, Int> {
            val rw = if (swap) h else w
            val rh = if (swap) w else h
            val long = maxOf(rw, rh)
            if (long <= MAX_SIDE) return rw to rh
            val scale = MAX_SIDE.toDouble() / long
            return Math.round(rw * scale).toInt() to Math.round(rh * scale).toInt()
        }

        /** Largest power of two that keeps the decoded long side at or above [MAX_SIDE]. */
        fun sampleSize(w: Int, h: Int): Int {
            var s = 1
            val long = maxOf(w, h)
            while (long / (s * 2) >= MAX_SIDE) s *= 2
            return s
        }
    }
}
