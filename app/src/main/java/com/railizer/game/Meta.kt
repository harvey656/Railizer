package com.railizer.game

import kotlin.math.pow

enum class ModuleType(
    val title: String,
    val desc: String,
    val cost: Int,
    val rate: Float,
    val dmg: Float,
    val speed: Float
) {
    GATLING("GATLING", "Rapid fire, low damage", 0, 8f, 1f, 950f),
    SLUG("SLUG CANNON", "Slow and heavy. Knocks blocks back up the screen", 450, 1.5f, 7f, 780f),
    LASER("TWIN LASER", "Continuous beams. Damage ramps up on one target", 900, 0f, 1f, 0f)
}

enum class ChassisUp(val title: String, val desc: String, val max: Int, val base: Int) {
    FIRE_RATE("FIRE RATE", "+8% base fire rate", 10, 40),
    DAMAGE("DAMAGE", "+15% base damage", 10, 50),
    SLIDE("RAIL SLIDE", "+8% slide speed", 8, 35),
    SHIELD("SHIELD CHARGES", "+1 starting shield", 3, 200)
}

enum class TrackMod(val title: String, val desc: String, val max: Int, val base: Int) {
    BUMPERS("ELECTRIC BUMPERS", "Hit a rail end to fire a bolt up the edge", 3, 150),
    COLLECTOR("COLLECTOR BAR", "Scoops up shards you miss", 3, 120)
}

fun upgradeCost(base: Int, level: Int): Int = (base * 1.55.pow(level.toDouble())).toInt()

enum class Buff(val title: String, val color: Int) {
    OVERCLOCK("OVERCLOCK", 0xFFFFD83A.toInt()),
    MULTISHOT("MULTISHOT", 0xFF2EEAFF.toInt()),
    RICOCHET("RICOCHET", 0xFF4CFF6A.toInt()),
    CRYO("CRYO", 0xFF3E8BFF.toInt()),
    SHOCK("SHOCK", 0xFFB65CFF.toInt()),
    MAGNET("MAGNET", 0xFFFFFFFF.toInt())
}

enum class Attach(val title: String, val desc: String) {
    RAILGUN("RAILGUN BEAM", "Armor-piercing beam fires up the rail"),
    MORTAR("MORTAR", "Lobs splash shells at the lowest block"),
    PODS("SIDE PODS", "Drones ride the rail beside you"),
    REPAIR("NANO REPAIR", "+1 shield charge"),
    OVERCHARGE("OVERCHARGE", "+1 level on three random buffs")
}

/** Persistent meta-progression. Pure Kotlin so it can be tested off-device. */
class Profile {
    var scrap = 0
    var bestTime = 0f
    var bestScore = 0
    var runs = 0
    var selected = 0
    var sound = true
    val chassis = IntArray(ChassisUp.values().size)
    val track = IntArray(TrackMod.values().size)
    val unlocked = BooleanArray(ModuleType.values().size).also { it[0] = true }

    fun serialize(): String {
        val sb = StringBuilder()
        sb.append("scrap=").append(scrap).append('\n')
        sb.append("bestTime=").append(bestTime).append('\n')
        sb.append("bestScore=").append(bestScore).append('\n')
        sb.append("runs=").append(runs).append('\n')
        sb.append("selected=").append(selected).append('\n')
        sb.append("sound=").append(if (sound) 1 else 0).append('\n')
        sb.append("chassis=").append(chassis.joinToString(",")).append('\n')
        sb.append("track=").append(track.joinToString(",")).append('\n')
        sb.append("unlocked=").append(unlocked.joinToString(",") { if (it) "1" else "0" }).append('\n')
        return sb.toString()
    }

    companion object {
        fun parse(s: String?): Profile {
            val p = Profile()
            if (s.isNullOrEmpty()) return p
            try {
                for (line in s.lines()) {
                    val i = line.indexOf('=')
                    if (i < 0) continue
                    val k = line.substring(0, i)
                    val v = line.substring(i + 1)
                    when (k) {
                        "scrap" -> p.scrap = v.toInt()
                        "bestTime" -> p.bestTime = v.toFloat()
                        "bestScore" -> p.bestScore = v.toInt()
                        "runs" -> p.runs = v.toInt()
                        "selected" -> p.selected = v.toInt().coerceIn(0, ModuleType.values().size - 1)
                        "sound" -> p.sound = v == "1"
                        "chassis" -> fillInts(v, p.chassis)
                        "track" -> fillInts(v, p.track)
                        "unlocked" -> {
                            val parts = v.split(",")
                            for (j in parts.indices) if (j < p.unlocked.size) p.unlocked[j] = parts[j] == "1"
                            p.unlocked[0] = true
                        }
                    }
                }
            } catch (e: Exception) {
                // corrupt save: keep whatever parsed so far
            }
            if (!p.unlocked[p.selected]) p.selected = 0
            return p
        }

        private fun fillInts(v: String, out: IntArray) {
            val parts = v.split(",")
            for (j in parts.indices) if (j < out.size) out[j] = parts[j].toInt()
        }
    }
}
