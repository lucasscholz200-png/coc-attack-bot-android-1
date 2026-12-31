package com.example.cocattackbot

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class BotAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        GestureHelper.attach(this)
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Not used for perception — base scouting is done via screenshots
        // from ScreenCaptureService instead, since a game's OpenGL/Canvas
        // view usually exposes no useful AccessibilityNodeInfo tree. This
        // callback still has to exist for the service to be valid.
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
    }

    companion object {
        var instance: BotAccessibilityService? = null
        fun isReady(): Boolean = instance != null
    }
}
