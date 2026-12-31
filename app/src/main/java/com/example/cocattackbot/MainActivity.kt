package com.example.cocattackbot

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import java.io.File

class MainActivity : AppCompatActivity(), BotListener {

    private lateinit var statusText: TextView
    private lateinit var statsText: TextView
    private lateinit var startBotBtn: Button
    private lateinit var stopBotBtn: Button

    private var agent: AttackAgent? = null
    private var orchestrator: AttackOrchestrator? = null

    private val rewards = mutableListOf<Float>()
    private val starsLog = mutableListOf<Int>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        statsText = findViewById(R.id.statsText)
        startBotBtn = findViewById(R.id.startBotBtn)
        stopBotBtn = findViewById(R.id.stopBotBtn)

        findViewById<Button>(R.id.enableAccessibilityBtn).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.startCaptureBtn).setOnClickListener { requestScreenCapture() }
        startBotBtn.setOnClickListener { startBot() }
        stopBotBtn.setOnClickListener { stopBot() }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }

        loadExistingLog()
    }

    private fun requestScreenCapture() {
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        @Suppress("DEPRECATION")
        startActivityForResult(mgr.createScreenCaptureIntent(), REQ_SCREEN_CAPTURE)
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SCREEN_CAPTURE && resultCode == Activity.RESULT_OK && data != null) {
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenCaptureService.EXTRA_DATA, data)
            }
            startForegroundService(serviceIntent)
            statusText.text = "Status: screen capture running"
        }
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_GENERIC)
        return enabled.any { it.resolveInfo.serviceInfo.packageName == packageName }
    }

    private fun startBot() {
        if (!isAccessibilityServiceEnabled()) {
            statusText.text = "Status: enable the Accessibility Service first (step 1)"
            return
        }
        if (ScreenCaptureService.instance == null) {
            statusText.text = "Status: start screen capture first (step 2)"
            return
        }

        if (agent == null) agent = AttackAgent(this, Config.FEATURE_DIM)
        orchestrator = AttackOrchestrator(this, agent!!)

        startBotBtn.isEnabled = false
        stopBotBtn.isEnabled = true
        statusText.text = "Status: running"

        orchestrator?.start(
            numAttacks = 20,
            army = mapOf(
                "barbarian" to 20, "archer" to 20, "giant" to 6,
                "wizard" to 6, "goblin" to 10, "balloon" to 4, "dragon" to 0
            ),
            listener = this,
            scope = lifecycleScope
        )
    }

    private fun stopBot() {
        orchestrator?.stop()
        statusText.text = "Status: stopping after current attack..."
    }

    override fun onLog(line: String) {
        android.util.Log.i("CoCAttackBot", line)
    }

    override fun onResult(result: AttackResult) {
        rewards.add(result.reward)
        starsLog.add(result.stars)
        updateStats()
    }

    override fun onFinished() {
        startBotBtn.isEnabled = true
        stopBotBtn.isEnabled = false
        statusText.text = "Status: idle"
    }

    private fun loadExistingLog() {
        val file = File(getExternalFilesDir(null), "attack_log.csv")
        if (!file.exists()) return
        // Columns: attack_num,strategy,sector,stars,destruction_pct,reward,epsilon
        file.readLines().drop(1).forEach { line ->
            val parts = line.split(",")
            if (parts.size >= 7) {
                val reward = parts[5].toFloatOrNull() ?: return@forEach
                val stars = parts[3].toIntOrNull() ?: 0
                rewards.add(reward)
                starsLog.add(stars)
            }
        }
        updateStats()
    }

    private fun updateStats() {
        if (rewards.isEmpty()) return
        val avgReward = rewards.average()
        val avgStars = starsLog.average()
        val recent = rewards.takeLast(10)
        val recentAvg = recent.average()
        statsText.text = "Attacks logged: ${rewards.size}\n" +
            "Avg reward (all-time): %.2f\n".format(avgReward) +
            "Avg reward (last ${recent.size}): %.2f\n".format(recentAvg) +
            "Avg stars: %.2f".format(avgStars)
    }

    companion object {
        private const val REQ_SCREEN_CAPTURE = 1001
        private const val REQ_NOTIFICATIONS = 2001
    }
}
