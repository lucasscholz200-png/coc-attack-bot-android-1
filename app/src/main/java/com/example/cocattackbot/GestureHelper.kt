package com.example.cocattackbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Dispatches taps/swipes through the running BotAccessibilityService.
 * This is the on-device equivalent of the PC version's `adb shell input
 * tap/swipe` — it's how automation works system-wide without root.
 */
object GestureHelper {
    private var service: AccessibilityService? = null

    fun attach(service: AccessibilityService) {
        this.service = service
    }

    private fun jitter(v: Int, radius: Int = 3): Int = v + Random.nextInt(-radius, radius + 1)

    fun tap(x: Int, y: Int, durationMs: Long = 50) {
        val svc = service ?: return
        val path = Path().apply { moveTo(jitter(x).toFloat(), jitter(y).toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        svc.dispatchGesture(gesture, null, null)
    }

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long = 300) {
        val svc = service ?: return
        val path = Path().apply {
            moveTo(jitter(x1).toFloat(), jitter(y1).toFloat())
            lineTo(jitter(x2).toFloat(), jitter(y2).toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        svc.dispatchGesture(gesture, null, null)
    }

    suspend fun deployTroop(trayXY: Pair<Int, Int>, deployXY: Pair<Int, Int>, pauseMs: Long = 150) {
        tap(trayXY.first, trayXY.second)
        delay(50)
        tap(deployXY.first, deployXY.second)
        delay(pauseMs)
    }
}
