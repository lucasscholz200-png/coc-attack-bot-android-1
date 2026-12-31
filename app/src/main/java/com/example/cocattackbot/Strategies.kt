package com.example.cocattackbot

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class Deploy(val x: Int, val y: Int, val troop: String)

/**
 * Turns an abstract (strategy, sector) choice into a concrete, ordered
 * list of (x, y, troop) deployment points relative to the detected base
 * center. Mirrors strategies.py from the PC version.
 */
object Strategies {

    fun sectorAngle(sector: Int): Double = (360.0 / Config.NUM_SECTORS) * sector

    fun planDeployment(strategy: String, sector: Int, center: Pair<Int, Int>, radius: Double, army: Map<String, Int>): List<Deploy> {
        val (cx, cy) = center
        val baseAngle = sectorAngle(sector)
        val plan = mutableListOf<Deploy>()

        fun polar(angleDeg: Double): Pair<Int, Int> {
            val rad = angleDeg * PI / 180.0
            return (cx + radius * cos(rad)).toInt() to (cy + radius * sin(rad)).toInt()
        }

        when (strategy) {
            "mass_single_point" -> {
                val (x, y) = polar(baseAngle)
                army.forEach { (troop, count) -> repeat(count) { plan.add(Deploy(x, y, troop)) } }
            }

            "spread_perimeter" -> {
                val arcWidth = 90.0
                val nPoints = 10
                val names = army.keys.toList()
                if (names.isNotEmpty()) {
                    for (i in 0 until nPoints) {
                        val angle = baseAngle - arcWidth / 2 + arcWidth * i / (nPoints - 1)
                        val (x, y) = polar(angle)
                        plan.add(Deploy(x, y, names[i % names.size]))
                    }
                }
            }

            "edge_drag" -> {
                for (offset in listOf(-30.0, 30.0)) {
                    val (x, y) = polar(baseAngle + offset)
                    army.forEach { (troop, count) -> repeat(count / 2) { plan.add(Deploy(x, y, troop)) } }
                }
            }

            "funnel_center" -> {
                val tankTroops = army.filterKeys { it == "giant" }
                val rangedTroops = army.filterKeys { it != "giant" }
                val (x, y) = polar(baseAngle)
                tankTroops.forEach { (troop, count) -> repeat(count) { plan.add(Deploy(x, y, troop)) } }
                for (offset in listOf(-20.0, 20.0)) {
                    val (fx, fy) = polar(baseAngle + offset)
                    rangedTroops.forEach { (troop, count) -> repeat(count / 2) { plan.add(Deploy(fx, fy, troop)) } }
                }
            }

            "air_drop" -> {
                val nPoints = 8
                val troop = if ((army["dragon"] ?: 0) > 0) "dragon" else "balloon"
                if ((army[troop] ?: 0) > 0) {
                    for (i in 0 until nPoints) {
                        val angle = baseAngle + (360.0 / nPoints) * i
                        val (x, y) = polar(angle)
                        plan.add(Deploy(x, y, troop))
                    }
                }
            }

            else -> throw IllegalArgumentException("Unknown strategy: $strategy")
        }
        return plan
    }
}
