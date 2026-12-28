package com.company.gymme.gym.add

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class PhotoProcessorTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun jpeg(w: Int, h: Int, orientation: Int): File {
        val f = tmp.newFile()
        f.outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        ExifInterface(f.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            saveAttributes()
        }
        return f
    }

    private fun size(f: File): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        return o.outWidth to o.outHeight
    }

    @Test fun rotatesScalesAndDeletesSource() {
        val src = jpeg(4000, 3000, ExifInterface.ORIENTATION_ROTATE_90)
        val dst = File(tmp.root, "out.jpg")
        PhotoProcessor().process(src, dst)
        assertThat(src.exists()).isFalse()
        assertThat(size(dst)).isEqualTo(1200 to 1600)
        assertThat(BitmapFactory.decodeFile(dst.absolutePath)).isNotNull()
    }

    @Test fun smallImageNotUpscaled() {
        val src = jpeg(800, 600, ExifInterface.ORIENTATION_NORMAL)
        val dst = File(tmp.root, "out.jpg")
        PhotoProcessor().process(src, dst)
        assertThat(size(dst)).isEqualTo(800 to 600)
    }


    /**
     * Robolectric's JPEG codec does not round-trip pixels (everything decodes black), so pixel placement is
     * checked through the real Matrix: where does the source top-left corner of a 60x40 image end up?
     */
    private fun topLeftLandsAt(orientation: Int): String {
        val (rotation, flip) = PhotoProcessor.orientationOps(orientation)
        val m = PhotoProcessor.buildMatrix(rotation, flip, 1f)
        val pts = floatArrayOf(0f, 0f, 60f, 0f, 0f, 40f, 60f, 40f) // TL TR BL BR
        m.mapPoints(pts)
        val minX = minOf(pts[0], pts[2], pts[4], pts[6])
        val minY = minOf(pts[1], pts[3], pts[5], pts[7])
        val maxX = maxOf(pts[0], pts[2], pts[4], pts[6])
        val maxY = maxOf(pts[1], pts[3], pts[5], pts[7])
        val v = if (kotlin.math.abs(pts[1] - minY) < 0.5f) "T" else "B"
        val h = if (kotlin.math.abs(pts[0] - minX) < 0.5f) "L" else "R"
        check(maxX > minX && maxY > minY)
        return v + h
    }

    @Test fun orientation3TopLeftToBottomRight() = assertThat(topLeftLandsAt(ExifInterface.ORIENTATION_ROTATE_180)).isEqualTo("BR")
    @Test fun orientation6TopLeftToTopRight() = assertThat(topLeftLandsAt(ExifInterface.ORIENTATION_ROTATE_90)).isEqualTo("TR")
    @Test fun orientation8TopLeftToBottomLeft() = assertThat(topLeftLandsAt(ExifInterface.ORIENTATION_ROTATE_270)).isEqualTo("BL")
    @Test fun orientation5TopLeftStaysTopLeft() = assertThat(topLeftLandsAt(ExifInterface.ORIENTATION_TRANSPOSE)).isEqualTo("TL")
    @Test fun orientation7TopLeftToBottomRight() = assertThat(topLeftLandsAt(ExifInterface.ORIENTATION_TRANSVERSE)).isEqualTo("BR")
    @Test fun orientation2TopLeftToTopRight() = assertThat(topLeftLandsAt(ExifInterface.ORIENTATION_FLIP_HORIZONTAL)).isEqualTo("TR")
    @Test fun orientation4TopLeftToBottomLeft() = assertThat(topLeftLandsAt(ExifInterface.ORIENTATION_FLIP_VERTICAL)).isEqualTo("BL")

    @Test fun orientationOpsRotateThenMirror() {
        assertThat(PhotoProcessor.orientationOps(ExifInterface.ORIENTATION_TRANSPOSE)).isEqualTo(90f to true)
        assertThat(PhotoProcessor.orientationOps(ExifInterface.ORIENTATION_TRANSVERSE)).isEqualTo(270f to true)
    }

    @Test fun targetSizeMath() {
        assertThat(PhotoProcessor.targetSize(4000, 3000, swap = true)).isEqualTo(1200 to 1600)
        assertThat(PhotoProcessor.targetSize(4000, 3000, swap = false)).isEqualTo(1600 to 1200)
        assertThat(PhotoProcessor.targetSize(1000, 500, swap = false)).isEqualTo(1000 to 500)
        assertThat(PhotoProcessor.targetSize(500, 1000, swap = true)).isEqualTo(1000 to 500)
    }

    @Test fun sampleSizeKeepsAtLeastTarget() {
        assertThat(PhotoProcessor.sampleSize(4000, 3000)).isEqualTo(2)
        assertThat(PhotoProcessor.sampleSize(1600, 1200)).isEqualTo(1)
        assertThat(PhotoProcessor.sampleSize(8000, 6000)).isEqualTo(4)
    }
}
