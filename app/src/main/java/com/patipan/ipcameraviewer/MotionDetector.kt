package com.patipan.ipcameraviewer

import android.graphics.Bitmap
import kotlin.math.abs

/** Compares small grayscale frames. Raise AREA or PIXEL to make it less sensitive. */
class MotionDetector {
    private var previous: IntArray? = null
    private var hits = 0

    fun reset() {
        previous = null
        hits = 0
    }

    fun moved(frame: Bitmap): Boolean {
        val pixels = IntArray(frame.width * frame.height)
        frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
        // Skip the top and bottom rows, where the camera draws its name and clock.
        val skip = frame.width * (frame.height / 10 + 1)
        val gray = IntArray(pixels.size - 2 * skip) {
            val p = pixels[it + skip]
            (((p shr 16) and 255) * 3 + ((p shr 8) and 255) * 6 + (p and 255)) / 10
        }
        val old = previous
        previous = gray
        if (old == null) return false
        // Remove overall brightness changes such as a passing cloud.
        val shift = (gray.sum() - old.sum()) / gray.size
        val changed = gray.indices.count { abs(gray[it] - old[it] - shift) > PIXEL }
        hits = if (changed > gray.size * AREA) hits + 1 else 0
        return hits >= 2
    }

    private companion object {
        const val PIXEL = 25
        const val AREA = 0.015
    }
}
