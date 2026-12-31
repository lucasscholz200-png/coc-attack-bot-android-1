package com.example.cocattackbot

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class AttackResult(
    val attackNum: Int,
    val strategy: String,
    val sector: Int,
    val stars: Int,
    val destructionPct: Float,
    val reward: Float,
    val epsilon: Float
)

interface BotListener {
    fun onLog(line: String)
    fun onResult(result: AttackResult)
    fun onFinished()
}

/**
 * Orchestrates one full attack — scout, decide, execute, read result,
 * update the agent — and a loop that repeats it. Mirrors attack_manager.py
 * + train.py from the PC version.
 */
class AttackOrchestrator(context: Context, private val agent: AttackAgent) {

    @Volatile
    var running = false
        private set

    private var attackNum = 0
    private var job: Job? = null

    private val baseDir = context.getExternalFilesDir(null) ?: context.filesDir
    private val templatesDir = File(baseDir, "templates").apply { mkdirs() }
    private val logFile = File(baseDir, "attack_log.csv")

    fun start(numAttacks: Int, army: Map<String, Int>, listener: BotListener, scope: CoroutineScope) {
        if (running) return
        running = true
        job = scope.launch(Dispatchers.Default) {
            ensureLogHeader()
            for (i in 1..numAttacks) {
                if (!running) break
                try {
                    val result = runOneAttack(army)
                    attackNum++
                    appendLog(result)
                    withContext(Dispatchers.Main) {
                        listener.onLog("[$attackNum/$numAttacks] $result")
                        listener.onResult(result)
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { listener.onLog("ERROR: ${e.message}") }
                    break
                }
            }
            running = false
            withContext(Dispatchers.Main) { listener.onFinished() }
        }
    }

    fun stop() {
        running = false
    }

    private suspend fun runOneAttack(army: Map<String, Int>): AttackResult {
        // 1. Enter matchmaking / load an opponent base.
        GestureHelper.tap(Config.ATTACK_BUTTON_POS.first, Config.ATTACK_BUTTON_POS.second)
        delay(2000)

        // 2. Scout the base.
        val screen = ScreenCaptureService.awaitFrame()
            ?: throw IllegalStateException("No screen frame — is screen capture running? (step 2)")
        val templates = loadTemplates()
        val detections = TemplateMatcher.matchAll(screen, templates)
        val center = estimateCenter(detections, screen.width, screen.height)
        val features = fingerprint(detections, center, Config.NUM_SECTORS)

        // 3. Decide strategy via the learning agent.
        val (strategy, sector) = agent.choose(features)
        val radius = minOf(screen.width, screen.height) * 0.42
        val plan = Strategies.planDeployment(strategy, sector, center, radius, army)

        // 4. Execute the deployment plan.
        val housingSent = plan.size
        for (d in plan) {
            val tray = Config.TROOP_TRAY_POSITIONS[d.troop] ?: continue
            GestureHelper.deployTroop(tray, d.x to d.y)
        }

        // 5. Wait out the battle timer (CoC attacks run up to ~3 minutes).
        delay(170_000)

        // 6. Read the result and update the agent.
        val resultScreen = ScreenCaptureService.awaitFrame() ?: screen
        val stars = countStars(resultScreen)
        // Placeholder: swap in an OCR or destruction-bar reading for a real
        // percentage (see result_reader.py's OCR approach in the PC version).
        val destruction = stars / 3f * 100f
        val housingLostEstimate = (housingSent * (1 - stars / 3f)).toInt()

        val reward = rewardFromResult(stars, destruction, housingLostEstimate, housingSent)
        agent.update(features, strategy to sector, reward)

        // 7. Return home.
        GestureHelper.tap(Config.END_BATTLE_BUTTON_POS.first, Config.END_BATTLE_BUTTON_POS.second)
        delay(1000)
        GestureHelper.tap(Config.RETURN_HOME_BUTTON_POS.first, Config.RETURN_HOME_BUTTON_POS.second)
        delay(1500)

        return AttackResult(attackNum + 1, strategy, sector, stars, destruction, reward, agent.epsilon)
    }

    private fun loadTemplates(): Map<String, Bitmap> {
        return templatesDir.listFiles { f -> f.extension.equals("png", ignoreCase = true) }
            ?.associate { it.nameWithoutExtension to BitmapFactory.decodeFile(it.path) }
            ?.filterValues { it != null }
            ?.mapValues { it.value!! }
            ?: emptyMap()
    }

    private fun estimateCenter(detections: List<Detection>, w: Int, h: Int): Pair<Int, Int> {
        if (detections.isEmpty()) return w / 2 to h / 2
        return detections.map { it.x }.average().toInt() to detections.map { it.y }.average().toInt()
    }

    private fun fingerprint(detections: List<Detection>, center: Pair<Int, Int>, sectors: Int): FloatArray {
        val categories = listOf("defense", "resource", "townhall", "wall", "other")
        val vec = FloatArray(sectors * categories.size)
        val (cx, cy) = center
        for (d in detections) {
            val dx = d.x - cx
            val dy = d.y - cy
            var angle = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble()))
            if (angle < 0) angle += 360
            val sector = (angle / (360.0 / sectors)).toInt().coerceIn(0, sectors - 1)
            val idx = sector * categories.size + categories.indexOf(categorize(d.label))
            vec[idx] = vec[idx] + 1f
        }
        val norm = kotlin.math.sqrt(vec.sumOf { (it * it).toDouble() }).toFloat()
        return if (norm > 0f) FloatArray(vec.size) { vec[it] / norm } else vec
    }

    private fun categorize(label: String): String {
        val l = label.lowercase()
        return when {
            listOf("cannon", "tower", "mortar", "tesla", "inferno", "xbow", "wizard_tower").any { l.contains(it) } -> "defense"
            listOf("gold", "elixir", "storage", "mine", "collector", "drill").any { l.contains(it) } -> "resource"
            l.contains("townhall") || l.contains("town_hall") -> "townhall"
            l.contains("wall") -> "wall"
            else -> "other"
        }
    }

    private fun countStars(screen: Bitmap): Int {
        val starFile = File(templatesDir, "star_filled.png")
        if (!starFile.exists()) return 0
        val starTemplate = BitmapFactory.decodeFile(starFile.path) ?: return 0

        var count = 0
        for ((x, y) in Config.STAR_POSITIONS) {
            val region = safeCrop(screen, x - starTemplate.width / 2, y - starTemplate.height / 2, starTemplate.width, starTemplate.height)
                ?: continue
            if (TemplateMatcher.matchAll(region, mapOf("star" to starTemplate)).isNotEmpty()) count++
        }
        return count
    }

    private fun safeCrop(bmp: Bitmap, x: Int, y: Int, w: Int, h: Int): Bitmap? {
        val cx = x.coerceIn(0, bmp.width - 1)
        val cy = y.coerceIn(0, bmp.height - 1)
        val cw = w.coerceAtMost(bmp.width - cx)
        val ch = h.coerceAtMost(bmp.height - cy)
        if (cw <= 0 || ch <= 0) return null
        return Bitmap.createBitmap(bmp, cx, cy, cw, ch)
    }

    private fun ensureLogHeader() {
        if (!logFile.exists()) {
            logFile.writeText("attack_num,strategy,sector,stars,destruction_pct,reward,epsilon\n")
        }
    }

    private fun appendLog(r: AttackResult) {
        logFile.appendText("${r.attackNum},${r.strategy},${r.sector},${r.stars},${r.destructionPct},${r.reward},${r.epsilon}\n")
    }
}
