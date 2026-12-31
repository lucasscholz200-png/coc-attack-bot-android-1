package com.example.cocattackbot

import android.content.Context
import com.google.gson.Gson
import java.io.File
import kotlin.math.max
import kotlin.random.Random

typealias Arm = Pair<String, Int> // (strategy, sector)

/**
 * The "learns while attacking" part — a linear contextual bandit over
 * (strategy, sector) arms, same model as agent.py in the PC version.
 * State persists to JSON under external app storage so it survives
 * between runs (and so you can pull the file off the device to inspect
 * it without root).
 */
class AttackAgent(context: Context, private val featureDim: Int) {

    var epsilon: Float = Config.EPSILON_START
        private set

    private val arms: List<Arm> = Config.STRATEGIES.flatMap { s -> (0 until Config.NUM_SECTORS).map { s to it } }
    private val weights: MutableMap<Arm, FloatArray> = arms.associateWith { FloatArray(featureDim) }.toMutableMap()
    private val counts: MutableMap<Arm, Int> = arms.associateWith { 0 }.toMutableMap()

    private val file = File(context.getExternalFilesDir(null) ?: context.filesDir, "agent_state.json")
    private val gson = Gson()

    init {
        load()
    }

    fun choose(features: FloatArray): Arm {
        if (Random.nextFloat() < epsilon) return arms.random()
        return arms.maxByOrNull { dot(weights.getValue(it), features) } ?: arms.first()
    }

    fun update(features: FloatArray, arm: Arm, reward: Float) {
        val w = weights.getValue(arm)
        val error = reward - dot(w, features)
        for (i in w.indices) w[i] = w[i] + Config.LEARNING_RATE * error * features[i]
        counts[arm] = (counts[arm] ?: 0) + 1
        epsilon = max(Config.EPSILON_MIN, epsilon * Config.EPSILON_DECAY)
        save()
    }

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    private data class Persisted(val epsilon: Float, val weights: Map<String, FloatArray>, val counts: Map<String, Int>)

    private fun keyOf(arm: Arm) = "${arm.first}|${arm.second}"

    private fun keyToArm(key: String): Arm? {
        val idx = key.lastIndexOf('|')
        if (idx < 0) return null
        val strategy = key.substring(0, idx)
        val sector = key.substring(idx + 1).toIntOrNull() ?: return null
        return strategy to sector
    }

    private fun save() {
        val persisted = Persisted(
            epsilon = epsilon,
            weights = weights.entries.associate { keyOf(it.key) to it.value },
            counts = counts.entries.associate { keyOf(it.key) to it.value }
        )
        file.parentFile?.mkdirs()
        file.writeText(gson.toJson(persisted))
    }

    private fun load() {
        if (!file.exists()) return
        val persisted = try {
            gson.fromJson(file.readText(), Persisted::class.java)
        } catch (e: Exception) {
            null
        } ?: return
        epsilon = persisted.epsilon
        persisted.weights.forEach { (k, v) ->
            keyToArm(k)?.let { arm -> weights[arm]?.let { System.arraycopy(v, 0, it, 0, minOf(v.size, it.size)) } }
        }
        persisted.counts.forEach { (k, v) -> keyToArm(k)?.let { counts[it] = v } }
    }
}

fun rewardFromResult(stars: Int, destructionPct: Float, housingLost: Int, housingSent: Int): Float {
    val starReward = stars * 1.0f
    val destructionReward = destructionPct / 100f
    val efficiency = 1.0f - (housingLost.toFloat() / maxOf(housingSent, 1))
    return starReward + destructionReward + 0.5f * efficiency
}
