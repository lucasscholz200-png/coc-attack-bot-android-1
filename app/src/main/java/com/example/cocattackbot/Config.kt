package com.example.cocattackbot

/**
 * All the tunables. The troop tray / button coordinates below are
 * placeholders — calibrate them for your own screen resolution and the
 * current game UI (take a screenshot, measure pixel positions).
 */
object Config {
    const val NUM_SECTORS = 16
    val STRATEGIES = listOf("edge_drag", "funnel_center", "mass_single_point", "spread_perimeter", "air_drop")

    const val LEARNING_RATE = 0.1f
    const val EPSILON_START = 0.3f
    const val EPSILON_MIN = 0.03f
    const val EPSILON_DECAY = 0.97f

    // Must match NUM_SECTORS * number of categories in AttackOrchestrator.fingerprint()
    const val FEATURE_DIM = NUM_SECTORS * 5

    const val MATCH_THRESHOLD = 0.75f

    // --- Calibrate these for your device/resolution and game version ---
    val TROOP_TRAY_POSITIONS: Map<String, Pair<Int, Int>> = mapOf(
        "barbarian" to (80 to 1400),
        "archer" to (220 to 1400),
        "giant" to (360 to 1400),
        "wizard" to (500 to 1400),
        "goblin" to (640 to 1400),
        "balloon" to (780 to 1400),
        "dragon" to (920 to 1400)
    )
    val ATTACK_BUTTON_POS = 980 to 1300
    val END_BATTLE_BUTTON_POS = 540 to 1250
    val RETURN_HOME_BUTTON_POS = 540 to 1000

    val STAR_POSITIONS = listOf(380 to 420, 540 to 360, 700 to 420)
}
