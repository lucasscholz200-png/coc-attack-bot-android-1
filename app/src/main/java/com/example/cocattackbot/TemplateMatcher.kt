package com.example.cocattackbot

import android.graphics.Bitmap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class Detection(val label: String, val x: Int, val y: Int, val w: Int, val h: Int, val score: Float)
data class FloatArray2D(val data: FloatArray, val w: Int, val h: Int)

/**
 * Pure-Kotlin, dependency-free template matcher: coarse-to-fine normalized
 * cross-correlation on downsampled grayscale images.
 *
 * This is a stop-gap. It's slow (easily a second or more per template on a
 * mid-range phone, depending on screenshot size and how many templates you
 * have) and less accurate than a real CV library. For anything beyond
 * quick experiments, swap this out for OpenCV for Android (see
 * README_ANDROID.md) and keep returning the same `Detection` type so
 * AttackOrchestrator doesn't need to change.
 */
object TemplateMatcher {

    private const val DOWNSCALE = 4
    private const val COARSE_STRIDE = 2

    fun matchAll(screen: Bitmap, templates: Map<String, Bitmap>, threshold: Float = Config.MATCH_THRESHOLD): List<Detection> {
        val screenGray = toGrayDownscaled(screen, DOWNSCALE)
        val detections = mutableListOf<Detection>()

        for ((label, template) in templates) {
            val templGray = toGrayDownscaled(template, DOWNSCALE)
            if (templGray.w >= screenGray.w || templGray.h >= screenGray.h) continue

            var best: Triple<Int, Int, Float>? = null
            var y = 0
            while (y <= screenGray.h - templGray.h) {
                var x = 0
                while (x <= screenGray.w - templGray.w) {
                    val score = ncc(screenGray, templGray, x, y)
                    if (best == null || score > best!!.third) best = Triple(x, y, score)
                    x += COARSE_STRIDE
                }
                y += COARSE_STRIDE
            }

            best?.let { (bx, by, score) ->
                if (score >= threshold) {
                    detections.add(
                        Detection(
                            label = label,
                            x = (bx + templGray.w / 2) * DOWNSCALE,
                            y = (by + templGray.h / 2) * DOWNSCALE,
                            w = template.width,
                            h = template.height,
                            score = score
                        )
                    )
                }
            }
        }
        return nonMaxSuppress(detections)
    }

    private fun toGrayDownscaled(bmp: Bitmap, factor: Int): FloatArray2D {
        val w = max(1, bmp.width / factor)
        val h = max(1, bmp.height / factor)
        val scaled = Bitmap.createScaledBitmap(bmp, w, h, true)
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        val data = FloatArray(w * h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            data[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }
        return FloatArray2D(data, w, h)
    }

    private fun ncc(screen: FloatArray2D, templ: FloatArray2D, ox: Int, oy: Int): Float {
        var sumS = 0f; var sumT = 0f; var sumST = 0f; var sumSS = 0f; var sumTT = 0f
        val n = templ.w * templ.h
        for (ty in 0 until templ.h) {
            val srow = (oy + ty) * screen.w
            val trow = ty * templ.w
            for (tx in 0 until templ.w) {
                val s = screen.data[srow + ox + tx]
                val t = templ.data[trow + tx]
                sumS += s; sumT += t; sumST += s * t; sumSS += s * s; sumTT += t * t
            }
        }
        val meanS = sumS / n
        val meanT = sumT / n
        val numerator = sumST - n * meanS * meanT
        val denom = sqrt(((sumSS - n * meanS * meanS) * (sumTT - n * meanT * meanT)).toDouble()).toFloat()
        return if (denom < 1e-6f) 0f else (numerator / denom).coerceIn(-1f, 1f)
    }

    private fun nonMaxSuppress(detections: List<Detection>, iouThresh: Float = 0.3f): List<Detection> {
        val sorted = detections.sortedByDescending { it.score }
        val kept = mutableListOf<Detection>()
        for (d in sorted) {
            if (kept.none { iou(it, d) > iouThresh }) kept.add(d)
        }
        return kept
    }

    private fun iou(a: Detection, b: Detection): Float {
        val ax1 = a.x - a.w / 2f; val ay1 = a.y - a.h / 2f; val ax2 = a.x + a.w / 2f; val ay2 = a.y + a.h / 2f
        val bx1 = b.x - b.w / 2f; val by1 = b.y - b.h / 2f; val bx2 = b.x + b.w / 2f; val by2 = b.y + b.h / 2f
        val ix1 = max(ax1, bx1); val iy1 = max(ay1, by1)
        val ix2 = min(ax2, bx2); val iy2 = min(ay2, by2)
        val iw = max(0f, ix2 - ix1); val ih = max(0f, iy2 - iy1)
        val inter = iw * ih
        val union = (ax2 - ax1) * (ay2 - ay1) + (bx2 - bx1) * (by2 - by1) - inter
        return if (union > 0f) inter / union else 0f
    }
}
