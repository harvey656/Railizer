package com.railizer.game

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.ceil

// ---------------------------------------------------------------------------
// World constants (virtual 9:16 playfield)
// ---------------------------------------------------------------------------
const val W = 540f
const val H = 960f
const val RAIL_Y = 884f
const val TRACK_L = 46f
const val TRACK_R = 494f

enum class Sfx { SHOOT, SLUG, HIT, THUMP, PICKUP, HURT, DRONE, DRONE_DOWN, UI, RAILGUN, MORTAR, BOOM, ZAP, OVER, BUMPER, CRYO }

interface Events {
    fun sfx(id: Sfx, rate: Float = 1f, vol: Float = 1f)
    fun haptic(strong: Boolean)
}

enum class Phase { READY, RUN, PICK, OVER }

enum class EType { SQUARE, TRI, HEX, SMALL, BAR, DRONE }

fun enemyColor(t: EType): Int = when (t) {
    EType.SQUARE -> 0xFFFF5C93.toInt()
    EType.TRI -> 0xFFFF9A2E.toInt()
    EType.HEX -> 0xFFB07CFF.toInt()
    EType.SMALL -> 0xFFFFB866.toInt()
    EType.BAR -> 0xFFFFE066.toInt()
    EType.DRONE -> 0xFF2EFFB5.toInt()
}

class Enemy(val type: EType, var x: Float, var y: Float, var hp: Float) {
    val maxHp = hp
    var hw = 20f
    var hh = 20f
    var vx = 0f
    var vy = 0f
    var state = 0
    var st = 0f
    var lockY = 0f
    var flash = 0f
    var slowT = 0f
    var slowAmt = 0f
    var kb = 0f
    var rot = 0f
    var dead = false
    val id = nextId++

    companion object {
        var nextId = 1
    }
}

class Bullet(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    var dmg: Float, var r: Float, var bounces: Int, val kind: Int
) {
    var dead = false
    var lastHit: Enemy? = null
    var pierce = false
    var hitSet: ArrayList<Enemy>? = null
}

class Shard(var x: Float, var y: Float, val buff: Int) {
    var t = 0f
    val seed = (x * 0.37f) % 6f
    var dead = false
}

class Hazard(var x: Float, var y: Float, var vx: Float, var vy: Float) {
    var rot = 0f
    var dead = false
}

class Particle(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    var life: Float, val maxLife: Float, val size: Float, val color: Int,
    val drag: Float, val grav: Float
)

class Floater(val x: Float, var y: Float, val text: String, val color: Int, var life: Float)
class Ring(val x: Float, val y: Float, val r1: Float, val maxLife: Float, val color: Int) { var life = maxLife }
class Arc(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val seed: Int, val vertical: Boolean) { var life = 0.2f }
class Shell(val sx: Float, val sy: Float, val tx: Float, val ty: Float, val dur: Float, val radius: Float, val dmg: Float) { var t = 0f }

class Game(val profile: Profile, private val ev: Events, private val rnd: Random = Random()) {
    var phase = Phase.READY

    // player
    var turretX = W / 2
    var recoil = 0f
    var maxShield = 3 + profile.chassis[ChassisUp.SHIELD.ordinal]
    var shield = maxShield
    var invuln = 0f
    var touching = false
    var edge = 0f
    val slideGain: Float get() = 1f + 0.08f * profile.chassis[ChassisUp.SLIDE.ordinal]

    // run stats
    var elapsed = 0f
    var score = 0
    var kills = 0
    var scrapRun = 0
    var combo = 0
    var comboT = 0f
    var earned = 0
    var newBest = false

    // time
    var timeScale = 1f
    var focus = 1f
    var descentPause = 0f
    var shake = 0f
    var flashRed = 0f

    // buffs & attachments
    val buffs = IntArray(Buff.values().size)
    val attach = IntArray(Attach.values().size)

    // entities
    val enemies = ArrayList<Enemy>()
    val bullets = ArrayList<Bullet>()
    val shards = ArrayList<Shard>()
    val hazards = ArrayList<Hazard>()
    val parts = ArrayList<Particle>()
    val floats = ArrayList<Floater>()
    val rings = ArrayList<Ring>()
    val arcs = ArrayList<Arc>()
    val shells = ArrayList<Shell>()
    val pickChoices = ArrayList<Attach>()

    // drone
    var drone: Enemy? = null
    var droneTimer = 30f

    // weapon state
    private var shootCd = 0f
    private var railCd = 0.8f
    private var mortarCd = 0.6f
    private var podCd = 0.3f
    private var bumperCd = 0f
    private var waveT = 1.0f
    val laserX = FloatArray(10)
    val laserEnd = FloatArray(10)
    var laserBeams = 0
    var laserRamp = 0f
    private var laserTarget: Enemy? = null
    private var laserProc = 0f
    private var laserSnd = 0f
    var railBeamT = 0f
    var railBeamX = 0f
    var railBeamW = 10f
    val podX = FloatArray(4) { W / 2 }

    // hit audio escalation
    private var hitCombo = 0
    private var hitComboT = 0f
    private var lastHitId = -1
    private var sfxHitCd = 0f

    private val module: ModuleType get() = ModuleType.values()[profile.selected]
    private fun lvl(c: ChassisUp) = profile.chassis[c.ordinal]
    private fun bumperLvl() = profile.track[TrackMod.BUMPERS.ordinal]
    private fun collectorLvl() = profile.track[TrackMod.COLLECTOR.ordinal]

    fun baseDmg(): Float = 2f * (1f + 0.15f * lvl(ChassisUp.DAMAGE))
    private fun rateMul(): Float = (1f + 0.08f * lvl(ChassisUp.FIRE_RATE)) * (1f + 0.18f * buffs[Buff.OVERCLOCK.ordinal])

    // ------------------------------------------------------------------ input
    fun touchDown() {
        touching = true
        if (phase == Phase.READY) phase = Phase.RUN
    }

    fun touchUp() {
        touching = false
        edge = 0f
    }

    fun moveBy(dx: Float) {
        turretX = (turretX + dx).coerceIn(TRACK_L, TRACK_R)
    }

    fun pick(i: Int) {
        if (phase != Phase.PICK || i < 0 || i >= pickChoices.size) return
        when (val a = pickChoices[i]) {
            Attach.REPAIR -> shield = min(maxShield + 2, shield + 1)
            Attach.OVERCHARGE -> repeat(3) {
                val b = rnd.nextInt(buffs.size)
                buffs[b] = min(5, buffs[b] + 1)
            }
            else -> attach[a.ordinal] = min(3, attach[a.ordinal] + 1)
        }
        ev.sfx(Sfx.PICKUP, 1.2f)
        addFloat(turretX, RAIL_Y - 80f, pickChoices[i].title, 0xFF2EFFB5.toInt())
        pickChoices.clear()
        phase = Phase.RUN
        descentPause = 3.5f
    }

    // ----------------------------------------------------------------- update
    fun update(dtReal: Float) {
        val dtr = min(dtReal, 0.05f)
        shake = max(0f, shake - dtr * 40f)
        flashRed = max(0f, flashRed - dtr * 1.5f)
        railBeamT = max(0f, railBeamT - dtr)
        recoil = max(0f, recoil - dtr * 6f)

        if (phase == Phase.PICK) return
        if (phase == Phase.OVER) {
            updateFx(dtr * 0.5f)
            return
        }

        if (edge != 0f) moveBy(edge * 340f * slideGain * dtr)
        if (phase == Phase.READY) {
            updateFx(dtr)
            return
        }

        // bullet-time while the thumb is lifted
        val target: Float
        if (!touching && focus > 0f) {
            target = 0.2f
            focus = max(0f, focus - dtr / 1.1f)
        } else {
            target = 1f
            if (touching) focus = min(1f, focus + dtr / 4f)
        }
        timeScale += (target - timeScale) * min(1f, dtr * 14f)
        val dt = dtr * timeScale

        elapsed += dt
        invuln = max(0f, invuln - dt)
        comboT -= dt
        if (comboT <= 0f) combo = 0
        descentPause = max(0f, descentPause - dt)
        hitComboT -= dtr
        if (hitComboT <= 0f) hitCombo = 0
        sfxHitCd -= dtr

        fireWeapons(dt)
        updateBullets(dt)
        updateEnemies(dt)
        updateShells(dt)
        updateShards(dt)
        updateHazards(dt)
        updateBumpers(dt)
        spawnDirector(dt)
        updateFx(dt)
        sweep()
    }

    private fun sweep() {
        enemies.removeAll { it.dead }
        bullets.removeAll { it.dead }
        shards.removeAll { it.dead }
        hazards.removeAll { it.dead }
    }

    private fun updateFx(dt: Float) {
        var i = 0
        while (i < parts.size) {
            val p = parts[i]
            p.life -= dt
            if (p.life <= 0f) {
                parts[i] = parts[parts.size - 1]; parts.removeAt(parts.size - 1); continue
            }
            val d = exp(-p.drag * dt)
            p.vx *= d; p.vy *= d
            p.vy += p.grav * dt
            p.x += p.vx * dt; p.y += p.vy * dt
            i++
        }
        floats.removeAll { it.life <= 0f }
        for (f in floats) { f.life -= dt; f.y -= 30f * dt }
        rings.removeAll { it.life <= 0f }
        for (r in rings) r.life -= dt
        arcs.removeAll { it.life <= 0f }
        for (a in arcs) a.life -= dt
    }

    // ---------------------------------------------------------------- weapons
    private fun fireWeapons(dt: Float) {
        laserBeams = 0
        if (!touching) {
            laserTarget = null
            laserRamp = max(0f, laserRamp - dt * 2f)
            shootCd = max(0f, shootCd)
            railCd = max(0f, railCd)
            mortarCd = max(0f, mortarCd)
            podCd = max(0f, podCd)
            updatePods(dt)
            return
        }
        val m = module
        if (m == ModuleType.LASER) {
            updateLaser(dt)
        } else {
            shootCd -= dt
            val rate = m.rate * rateMul()
            var guard = 0
            while (shootCd <= 0f && guard++ < 4) {
                shootCd += 1f / rate
                shoot(m)
            }
        }

        // Railgun
        val rl = attach[Attach.RAILGUN.ordinal]
        if (rl > 0) {
            railCd -= dt
            if (railCd <= 0f) {
                railCd = 2.5f - 0.35f * rl
                fireRail(rl)
            }
        }
        // Mortar
        val ml = attach[Attach.MORTAR.ordinal]
        if (ml > 0) {
            mortarCd -= dt
            if (mortarCd <= 0f) {
                var t: Enemy? = null
                for (e in enemies) {
                    if (e.dead || e.type == EType.DRONE || e.y < 20f) continue
                    if (t == null || e.y > t.y) t = e
                }
                if (t != null) {
                    mortarCd = 2.3f - 0.3f * ml
                    val dur = 0.7f
                    val tx = (t.x + t.vx * dur).coerceIn(10f, W - 10f)
                    val ty = t.y + t.vy * dur
                    shells.add(Shell(turretX, RAIL_Y - 30f, tx, ty, dur, 62f + 10f * ml, baseDmg() * (5f + 2.5f * ml)))
                    ev.sfx(Sfx.MORTAR, 1f, 0.7f)
                } else mortarCd = 0.3f
            }
        }
        // Side pods
        val pl = attach[Attach.PODS.ordinal]
        if (pl > 0) {
            podCd -= dt
            if (podCd <= 0f) {
                podCd = 0.42f / (1f + 0.1f * buffs[Buff.OVERCLOCK.ordinal])
                val n = pl + 1
                for (k in 0 until n) {
                    bullets.add(Bullet(podX[k], RAIL_Y - 26f, 0f, -900f, baseDmg() * 0.6f, 3f, buffs[Buff.RICOCHET.ordinal], 2))
                }
            }
        }
        updatePods(dt)
    }

    private fun updatePods(dt: Float) {
        val pl = attach[Attach.PODS.ordinal]
        if (pl <= 0) return
        for (k in 0 until pl + 1) {
            val off = (if (k % 2 == 0) -1f else 1f) * (58f + 40f * (k / 2))
            val tx = (turretX + off).coerceIn(14f, W - 14f)
            podX[k] += (tx - podX[k]) * min(1f, dt * 12f + 0.02f)
        }
    }

    private fun shoot(m: ModuleType) {
        val n = 1 + buffs[Buff.MULTISHOT.ordinal]
        val spd = m.speed * (1f + 0.08f * buffs[Buff.OVERCLOCK.ordinal])
        val dmg = baseDmg() * m.dmg
        val slug = m == ModuleType.SLUG
        for (i in 0 until n) {
            val off = i - (n - 1) / 2f
            val ang = (off * 3.4f * PI / 180.0).toFloat()
            bullets.add(
                Bullet(
                    turretX + off * 9f, RAIL_Y - 34f,
                    sin(ang) * spd, -cos(ang) * spd,
                    dmg, if (slug) 8f else 3.5f, buffs[Buff.RICOCHET.ordinal], if (slug) 1 else 0
                )
            )
        }
        if (slug) {
            recoil = 1f
            railSparks(turretX, 14)
            shake = max(shake, 3f)
            ev.sfx(Sfx.SLUG, 1f, 0.9f)
        } else {
            recoil = min(1f, recoil + 0.3f)
            ev.sfx(Sfx.SHOOT, 0.95f + rnd.nextFloat() * 0.15f, 0.3f)
        }
    }

    private fun fireRail(lv: Int) {
        val w = 8f + 3f * lv
        val d = baseDmg() * (10f + 4f * lv)
        for (i in 0 until enemies.size) {
            val e = enemies[i]
            if (e.dead || e.y >= RAIL_Y) continue
            if (abs(e.x - turretX) < e.hw + w) damage(e, d)
        }
        railBeamT = 0.25f
        railBeamX = turretX
        railBeamW = w
        recoil = 1f
        shake = max(shake, 5f)
        ev.sfx(Sfx.RAILGUN, 1f, 0.9f)
        railSparks(turretX, 10)
    }

    private fun updateLaser(dt: Float) {
        val n = 2 + buffs[Buff.MULTISHOT.ordinal]
        laserBeams = n
        val perBeam = 11f * (1f + 0.15f * lvl(ChassisUp.DAMAGE)) * rateMul()
        var main: Enemy? = null
        val hits = arrayOfNulls<Enemy>(n)
        for (i in 0 until n) {
            val bx = turretX + (i - (n - 1) / 2f) * 12f
            laserX[i] = bx
            var best: Enemy? = null
            for (e in enemies) {
                if (e.dead || e.y - e.hh > RAIL_Y - 30f) continue
                if (abs(e.x - bx) <= e.hw + 2f && (best == null || e.y > best.y)) best = e
            }
            hits[i] = best
            laserEnd[i] = if (best != null) best.y + best.hh else 0f
            if (main == null && best != null) main = best
        }
        if (main != null && main === laserTarget) laserRamp += dt else {
            laserTarget = main
            laserRamp = laserRamp * 0.3f
        }
        val mult = 1f + min(laserRamp, 2.5f)
        for (i in 0 until n) {
            val e = hits[i] ?: continue
            if (e.dead) continue
            if (e.type == EType.BAR) {
                if (rnd.nextFloat() < 0.4f) spark(laserX[i], laserEnd[i], 0xFFFFFFFF.toInt(), 1)
                continue
            }
            damage(e, perBeam * mult * dt)
        }
        laserProc -= dt
        if (laserProc <= 0f) {
            laserProc = 0.22f
            for (i in 0 until n) {
                val e = hits[i] ?: continue
                if (!e.dead && e.type != EType.BAR) procs(e, 3f)
            }
        }
        laserSnd -= dt
        if (laserSnd <= 0f && main != null) {
            laserSnd = 0.11f
            ev.sfx(Sfx.HIT, min(2f, 0.8f + laserRamp * 0.45f), 0.35f)
        }
        if (main != null) {
            val b = main
            spark(b.x + (rnd.nextFloat() - 0.5f) * b.hw, b.y + b.hh, 0xFF9CF4FF.toInt(), 1)
        }
    }

    private fun updateBullets(dt: Float) {
        for (bi in 0 until bullets.size) {
            val b = bullets[bi]
            if (b.dead) continue
            b.x += b.vx * dt
            b.y += b.vy * dt
            if (b.x < b.r) {
                if (b.bounces > 0 && b.vx < 0f) {
                    b.x = b.r; b.vx = -b.vx; b.bounces--; b.lastHit = null
                    spark(b.x, b.y, 0xFF4CFF6A.toInt(), 3)
                } else if (b.x < -30f) b.dead = true
            } else if (b.x > W - b.r) {
                if (b.bounces > 0 && b.vx > 0f) {
                    b.x = W - b.r; b.vx = -b.vx; b.bounces--; b.lastHit = null
                    spark(b.x, b.y, 0xFF4CFF6A.toInt(), 3)
                } else if (b.x > W + 30f) b.dead = true
            }
            if (b.y < b.r && b.vy < 0f) {
                if (b.bounces > 0) {
                    b.y = b.r; b.vy = -b.vy; b.bounces--; b.lastHit = null
                    spark(b.x, b.y, 0xFF4CFF6A.toInt(), 3)
                } else if (b.y < -30f) b.dead = true
            }
            if (b.y > H + 20f) b.dead = true
            if (b.dead) continue

            for (ei in 0 until enemies.size) {
                val e = enemies[ei]
                if (e.dead || e === b.lastHit) continue
                val dx = b.x - e.x
                val dy = b.y - e.y
                val ox = e.hw + b.r - abs(dx)
                val oy = e.hh + b.r - abs(dy)
                if (ox <= 0f || oy <= 0f) continue
                val hs = b.hitSet
                if (hs != null && hs.contains(e)) continue
                val sideHit = ox < oy
                // armored bottom of shielded bars
                if (e.type == EType.BAR && !sideHit && dy > 0f && b.vy < 0f && !b.pierce) {
                    b.dead = true
                    spark(b.x, e.y + e.hh, 0xFFFFFFFF.toInt(), 4)
                    if (sfxHitCd <= 0f) { ev.sfx(Sfx.HIT, 0.5f, 0.3f); sfxHitCd = 0.05f }
                    break
                }
                bulletHit(b, e)
                if (!b.pierce) {
                    if (sideHit && b.bounces > 0) {
                        b.vx = -b.vx; b.bounces--
                        b.x = if (dx > 0f) e.x + e.hw + b.r + 0.5f else e.x - e.hw - b.r - 0.5f
                        b.lastHit = e
                    } else {
                        b.dead = true
                    }
                } else {
                    var set = b.hitSet
                    if (set == null) { set = ArrayList(4); b.hitSet = set }
                    set.add(e)
                }
                if (b.dead) break
            }
        }
    }

    private fun bulletHit(b: Bullet, e: Enemy) {
        if (e.id == lastHitId && hitComboT > 0f) hitCombo++ else hitCombo = 0
        lastHitId = e.id
        hitComboT = 0.45f
        if (sfxHitCd <= 0f) {
            ev.sfx(Sfx.HIT, scaleRate(hitCombo), 0.5f)
            sfxHitCd = 0.035f
        }
        spark(b.x, b.y, 0xFFFFFFFF.toInt(), 2)
        if (b.kind == 1 && e.type != EType.DRONE) {
            e.kb += if (e.type == EType.BAR) 260f else 420f
            shake = max(shake, 4f)
        }
        val killed = damage(e, b.dmg)
        if (!killed) procs(e, b.dmg)
    }

    private fun scaleRate(c: Int): Float {
        val semis = intArrayOf(0, 2, 4, 7, 9, 12)
        val s = semis[min(c, semis.size - 1)]
        return min(2f, 2f.pow(s / 12f))
    }

    /** Applies damage; returns true if the enemy died. */
    private fun damage(e: Enemy, d: Float): Boolean {
        if (e.dead) return false
        e.hp -= d
        e.flash = 1f
        if (e.hp <= 0f) {
            killEnemy(e)
            return true
        }
        return false
    }

    private fun procs(e: Enemy, srcDmg: Float) {
        val cr = buffs[Buff.CRYO.ordinal]
        if (cr > 0) {
            val rad = 34f + 11f * cr
            for (o in enemies) {
                if (o.dead || o.type == EType.DRONE) continue
                if (hypot(o.x - e.x, o.y - e.y) < rad + o.hw * 0.6f) {
                    o.slowT = 2.4f
                    o.slowAmt = min(0.7f, 0.2f + 0.1f * cr)
                }
            }
            if (rnd.nextFloat() < 0.35f) rings.add(Ring(e.x, e.y, rad, 0.3f, Buff.CRYO.color))
        }
        val sh = buffs[Buff.SHOCK.ordinal]
        if (sh > 0 && rnd.nextFloat() < 0.3f + 0.08f * sh) {
            chain(e, srcDmg * 0.6f, 1 + sh)
        }
    }

    private fun chain(from: Enemy, d: Float, links: Int) {
        var cur = from
        val visited = ArrayList<Enemy>(6)
        visited.add(from)
        for (k in 0 until links) {
            var best: Enemy? = null
            var bd = 170f * 170f
            for (o in enemies) {
                if (o.dead || visited.contains(o)) continue
                val ddx = o.x - cur.x
                val ddy = o.y - cur.y
                val dd = ddx * ddx + ddy * ddy
                if (dd < bd) { bd = dd; best = o }
            }
            val t = best ?: break
            arcs.add(Arc(cur.x, cur.y, t.x, t.y, rnd.nextInt(), false))
            visited.add(t)
            damage(t, d)
            cur = t
        }
        if (visited.size > 1) ev.sfx(Sfx.ZAP, 0.9f + rnd.nextFloat() * 0.3f, 0.35f)
    }

    // ---------------------------------------------------------------- enemies
    private fun updateEnemies(dt: Float) {
        val paused = descentPause > 0f
        for (ei in 0 until enemies.size) {
            val e = enemies[ei]
            if (e.dead) continue
            e.flash = max(0f, e.flash - dt * 6f)
            e.rot += dt * 0.8f
            if (e.slowT > 0f) e.slowT -= dt
            val mv = dt * (if (e.slowT > 0f) 1f - e.slowAmt else 1f)
            if (e.kb > 1f) {
                e.y -= e.kb * dt
                e.kb *= exp(-7f * dt)
            } else e.kb = 0f

            if (e.type == EType.DRONE) {
                e.x += e.vx * dt
                if ((e.vx > 0f && e.x > W + 70f) || (e.vx < 0f && e.x < -70f)) {
                    e.dead = true
                    drone = null
                }
                continue
            }
            if (paused) continue

            when (e.type) {
                EType.SQUARE, EType.HEX -> e.y += e.vy * mv
                EType.TRI -> updateTri(e, mv)
                EType.SMALL -> {
                    e.x += e.vx * mv
                    e.y += e.vy * mv
                    if (e.x < e.hw) { e.x = e.hw; e.vx = abs(e.vx) }
                    if (e.x > W - e.hw) { e.x = W - e.hw; e.vx = -abs(e.vx) }
                }
                EType.BAR -> {
                    e.y += e.vy * mv
                    e.x += e.vx * mv
                    if (e.x < e.hw) { e.x = e.hw; e.vx = abs(e.vx) }
                    if (e.x > W - e.hw) { e.x = W - e.hw; e.vx = -abs(e.vx) }
                }
                else -> {}
            }

            if (e.y >= RAIL_Y) {
                if (e.type == EType.TRI && e.state == 2) {
                    e.dead = true
                    if (abs(e.x - turretX) < e.hw + 22f) hurt(true) else {
                        railSparks(e.x, 12)
                        shake = max(shake, 5f)
                        ev.sfx(Sfx.BOOM, 1.4f, 0.4f)
                    }
                } else {
                    e.dead = true
                    hurt(true)
                }
            }
        }
    }

    private fun updateTri(e: Enemy, mv: Float) {
        when (e.state) {
            0 -> {
                e.y += 50f * mv
                if (e.y >= e.lockY) {
                    e.state = 1
                    e.st = 0f
                    ev.sfx(Sfx.DRONE, 1.6f, 0.35f)
                }
            }
            1 -> {
                e.st += mv
                if (e.st < 0.6f) {
                    val d = turretX - e.x
                    val lim = 300f * mv
                    e.x += d.coerceIn(-lim, lim)
                }
                if (e.st >= 1f) {
                    e.state = 2
                    e.vy = 640f
                }
            }
            else -> e.y += e.vy * mv
        }
    }

    private fun hurt(breach: Boolean) {
        if (invuln > 0f) return
        shield--
        invuln = if (breach) 1.0f else 1.4f
        shake = 14f
        flashRed = 0.5f
        combo = 0
        ev.haptic(true)
        ev.sfx(Sfx.HURT, 1f, 1f)
        railSparks(turretX, 22)
        if (shield <= 0) gameOver()
    }

    private fun gameOver() {
        if (phase == Phase.OVER) return
        phase = Phase.OVER
        ev.sfx(Sfx.OVER, 1f, 1f)
        earned = scrapRun + (elapsed / 5f).toInt()
        profile.scrap += earned
        profile.runs++
        if (elapsed > profile.bestTime) { profile.bestTime = elapsed; newBest = true }
        if (score > profile.bestScore) { profile.bestScore = score; newBest = true }
        for (i in 0 until 40) {
            burst(turretX, RAIL_Y - 20f, 0xFF2EEAFF.toInt(), 1, 320f, 4f)
        }
    }

    private fun killEnemy(e: Enemy) {
        e.dead = true
        if (e.type == EType.DRONE) {
            droneKilled(e)
            return
        }
        kills++
        combo++
        comboT = 2.4f
        val mult = 1f + min(combo, 40) / 10f
        val value = when (e.type) {
            EType.SQUARE -> 2
            EType.TRI -> 3
            EType.HEX -> 5
            EType.SMALL -> 1
            EType.BAR -> 8
            else -> 0
        }
        score += (value * 10 * mult).toInt()
        scrapRun += value + (elapsed / 60f).toInt()
        val col = enemyColor(e.type)
        burst(e.x, e.y, col, if (e.type == EType.BAR) 26 else 14, 230f, 3.5f)
        rings.add(Ring(e.x, e.y, e.hw + 14f, 0.25f, col))
        ev.sfx(Sfx.THUMP, 0.9f + rnd.nextFloat() * 0.2f, 0.9f)
        shake = max(shake, if (e.type == EType.HEX || e.type == EType.BAR) 7f else 3f)
        if (module == ModuleType.SLUG) railSparks(e.x, 6)

        if (e.type == EType.HEX) {
            for (s in 0 until 2) {
                val dir = if (s == 0) -1f else 1f
                val c = Enemy(EType.SMALL, e.x + dir * 14f, e.y, max(2f, ceil(e.maxHp * 0.25f)))
                c.hw = 12f; c.hh = 12f
                c.vx = dir * (95f + rnd.nextFloat() * 30f)
                c.vy = 105f + rnd.nextFloat() * 25f
                enemies.add(c)
            }
        }
        // shard drops
        val dropP = when (e.type) {
            EType.SQUARE -> 0.30f
            EType.TRI -> 0.35f
            EType.HEX -> 0.55f
            EType.SMALL -> 0.12f
            EType.BAR -> 1.5f
            else -> 0f
        }
        var roll = dropP
        while (roll > 0f) {
            if (rnd.nextFloat() < roll) shards.add(Shard(e.x + (rnd.nextFloat() - 0.5f) * 20f, e.y, randomBuff()))
            roll -= 1f
        }
        // red scrap debris
        val debris = when (e.type) {
            EType.SQUARE -> if (rnd.nextFloat() < 0.14f) 1 else 0
            EType.TRI -> if (rnd.nextFloat() < 0.12f) 1 else 0
            EType.HEX -> 1 + (if (rnd.nextFloat() < 0.5f) 1 else 0)
            EType.SMALL -> if (rnd.nextFloat() < 0.05f) 1 else 0
            EType.BAR -> 2 + rnd.nextInt(2)
            else -> 0
        }
        for (k in 0 until debris) {
            hazards.add(Hazard(e.x + (rnd.nextFloat() - 0.5f) * 30f, e.y, (rnd.nextFloat() - 0.5f) * 80f, 160f + rnd.nextFloat() * 70f))
        }
    }

    private fun randomBuff(): Int {
        var pick = rnd.nextInt(buffs.size)
        if (buffs[pick] >= 5) pick = rnd.nextInt(buffs.size)
        return pick
    }

    private fun droneKilled(e: Enemy) {
        drone = null
        score += 300
        ev.sfx(Sfx.DRONE_DOWN, 1f, 1f)
        burst(e.x, e.y, enemyColor(EType.DRONE), 40, 300f, 4f)
        rings.add(Ring(e.x, e.y, 90f, 0.5f, enemyColor(EType.DRONE)))
        shake = 8f
        // build three distinct choices from attachments that are not maxed
        val pool = ArrayList<Attach>()
        for (a in Attach.values()) {
            if (a == Attach.REPAIR || a == Attach.OVERCHARGE || attach[a.ordinal] < 3) pool.add(a)
        }
        pickChoices.clear()
        while (pickChoices.size < 3 && pool.isNotEmpty()) {
            pickChoices.add(pool.removeAt(rnd.nextInt(pool.size)))
        }
        phase = Phase.PICK
    }

    // ----------------------------------------------------- shells/shards/etc
    private fun updateShells(dt: Float) {
        var i = 0
        while (i < shells.size) {
            val s = shells[i]
            s.t += dt
            if (s.t >= s.dur) {
                explode(s)
                shells.removeAt(i)
            } else i++
        }
    }

    private fun explode(s: Shell) {
        for (i in 0 until enemies.size) {
            val e = enemies[i]
            if (e.dead) continue
            if (hypot(e.x - s.tx, e.y - s.ty) < s.radius + e.hw * 0.7f) damage(e, s.dmg)
        }
        for (h in hazards) if (hypot(h.x - s.tx, h.y - s.ty) < s.radius) h.dead = true
        rings.add(Ring(s.tx, s.ty, s.radius, 0.35f, 0xFFFFA040.toInt()))
        burst(s.tx, s.ty, 0xFFFFA040.toInt(), 22, 260f, 4f)
        shake = max(shake, 6f)
        ev.sfx(Sfx.BOOM, 1f, 0.8f)
    }

    private fun updateShards(dt: Float) {
        val mg = buffs[Buff.MAGNET.ordinal]
        for (s in shards) {
            if (s.dead) continue
            s.t += dt
            s.y += 92f * dt
            s.x += sin(s.t * 3f + s.seed) * 18f * dt
            if (mg > 0) {
                val dx = turretX - s.x
                val dy = (RAIL_Y - 20f) - s.y
                val d = hypot(dx, dy)
                if (d < 75f + 50f * mg && d > 1f) {
                    val pull = (260f + 80f * mg) * dt
                    s.x += dx / d * pull
                    s.y += dy / d * pull
                }
            }
            if (s.y > RAIL_Y - 44f && s.y < RAIL_Y + 20f && abs(s.x - turretX) < 34f) {
                collect(s.buff)
                s.dead = true
                burst(s.x, s.y, Buff.values()[s.buff].color, 8, 140f, 3f)
            } else if (s.y > RAIL_Y + 16f) {
                s.dead = true
                val cl = collectorLvl()
                if (cl > 0) {
                    scrapRun += 2 * cl
                    rings.add(Ring(s.x, RAIL_Y + 14f, 26f, 0.3f, 0xFFFFE066.toInt()))
                    if (rnd.nextFloat() < 0.18f * cl) collect(s.buff)
                    ev.sfx(Sfx.UI, 1.6f, 0.3f)
                } else {
                    burst(s.x, RAIL_Y + 8f, 0xFF667799.toInt(), 3, 60f, 2f)
                }
            }
        }
    }

    private fun collect(b: Int) {
        scrapRun += 2
        val bf = Buff.values()[b]
        if (buffs[b] < 5) {
            buffs[b]++
            addFloat(turretX, RAIL_Y - 70f, bf.title + " x" + buffs[b], bf.color)
        } else {
            score += 50
            scrapRun += 3
            addFloat(turretX, RAIL_Y - 70f, bf.title + " MAX", bf.color)
        }
        rings.add(Ring(turretX, RAIL_Y - 20f, 46f, 0.3f, bf.color))
        ev.sfx(Sfx.PICKUP, 0.9f + 0.1f * buffs[b], 0.8f)
    }

    private fun updateHazards(dt: Float) {
        for (h in hazards) {
            if (h.dead) continue
            h.x += h.vx * dt
            h.y += h.vy * dt
            h.rot += dt * 5f
            if (h.y > H + 20f) { h.dead = true; continue }
            if (h.y > RAIL_Y - 40f && h.y < RAIL_Y + 14f && abs(h.x - turretX) < 30f) {
                h.dead = true
                if (invuln <= 0f) hurt(false)
                burst(h.x, h.y, 0xFFFF2D2D.toInt(), 10, 200f, 3f)
            }
        }
    }

    private fun updateBumpers(dt: Float) {
        val lv = bumperLvl()
        if (lv <= 0) return
        bumperCd -= dt
        if (bumperCd > 0f) return
        if (turretX <= TRACK_L + 0.5f) fireBumper(TRACK_L - 12f, lv)
        else if (turretX >= TRACK_R - 0.5f) fireBumper(TRACK_R + 12f, lv)
    }

    private fun fireBumper(ex: Float, lv: Int) {
        bumperCd = 3.4f - 0.5f * lv
        val d = baseDmg() * (6f + 3f * lv)
        val reach = 70f + 10f * lv
        for (i in 0 until enemies.size) {
            val e = enemies[i]
            if (e.dead || e.type == EType.DRONE) continue
            if (abs(e.x - ex) < e.hw + reach) {
                damage(e, d)
                if (!e.dead) { e.slowT = 1.5f; e.slowAmt = 0.5f }
            }
        }
        for (h in hazards) if (abs(h.x - ex) < reach) h.dead = true
        arcs.add(Arc(ex, RAIL_Y, ex, 70f, rnd.nextInt(), true).also { it.life = 0.3f })
        shake = max(shake, 6f)
        railSparks(ex, 18)
        ev.sfx(Sfx.BUMPER, 1f, 0.8f)
    }

    // --------------------------------------------------------------- director
    private fun hpMul(): Float = 1f + elapsed / 48f

    private fun spawnSquare(x: Float, y: Float) {
        val e = Enemy(EType.SQUARE, x, y, ceil(6f * hpMul()))
        e.hw = 22f; e.hh = 22f
        e.vy = 30f + min(elapsed * 0.1f, 24f)
        enemies.add(e)
    }

    private fun spawnTri(x: Float, y: Float) {
        val e = Enemy(EType.TRI, x, y, ceil(4f * hpMul()))
        e.hw = 18f; e.hh = 18f
        e.lockY = 110f + rnd.nextFloat() * 230f
        enemies.add(e)
    }

    private fun spawnHex(x: Float, y: Float) {
        val e = Enemy(EType.HEX, x, y, ceil(15f * hpMul()))
        e.hw = 27f; e.hh = 27f
        e.vy = 32f
        enemies.add(e)
    }

    private fun spawnBar(x: Float, y: Float) {
        val e = Enemy(EType.BAR, x, y, ceil(32f * hpMul()))
        e.hw = 80f; e.hh = 14f
        e.vy = 24f
        e.vx = (if (rnd.nextBoolean()) 1f else -1f) * (18f + rnd.nextFloat() * 14f)
        enemies.add(e)
    }

    private fun spawnRow(n: Int, y: Float) {
        val slots = ArrayList<Int>()
        for (i in 0 until 6) slots.add(i)
        val colW = W / 6f
        for (k in 0 until min(n, 6)) {
            val s = slots.removeAt(rnd.nextInt(slots.size))
            spawnSquare(colW * (s + 0.5f) + (rnd.nextFloat() - 0.5f) * 16f, y - rnd.nextFloat() * 30f)
        }
    }

    private fun spawnDirector(dt: Float) {
        // supply drone every 30 seconds of play
        droneTimer -= dt
        if (droneTimer <= 0f && drone == null) {
            droneTimer = 30f
            val left = rnd.nextBoolean()
            val d = Enemy(EType.DRONE, if (left) -50f else W + 50f, 78f, ceil(16f * (1f + elapsed / 100f)))
            d.hw = 32f; d.hh = 14f
            d.vx = if (left) 110f else -110f
            enemies.add(d)
            drone = d
            ev.sfx(Sfx.DRONE, 1f, 0.7f)
        }
        waveT -= dt
        if (waveT > 0f) return
        waveT = max(2.4f, 5.6f - elapsed / 70f) + rnd.nextFloat()
        var count = 0
        for (e in enemies) if (!e.dead && e.type != EType.DRONE) count++
        if (count > 30) return
        val t = elapsed
        val opts = ArrayList<Int>()
        opts.add(0); opts.add(0)
        if (t > 10f) { opts.add(1); opts.add(1) }
        if (t > 15f) opts.add(4)
        if (t > 22f) opts.add(2)
        if (t > 38f) { opts.add(3); opts.add(3) }
        when (opts[rnd.nextInt(opts.size)]) {
            0 -> spawnRow(min(6, 3 + (t / 35f).toInt()), -30f)
            1 -> {
                val n = min(4, 1 + (t / 50f).toInt() + rnd.nextInt(2))
                for (i in 0 until n) spawnTri(60f + rnd.nextFloat() * (W - 120f), -30f - i * 70f)
            }
            2 -> {
                val n = min(3, 1 + (t / 80f).toInt())
                for (i in 0 until n) spawnHex(120f + (W - 240f) * (if (n == 1) 0.5f else i / (n - 1f)), -40f - i * 30f)
            }
            3 -> {
                spawnBar(80f + rnd.nextFloat() * (W - 160f), -30f)
                spawnRow(2 + min(3, (t / 60f).toInt()), -110f)
            }
            else -> {
                spawnRow(3, -30f)
                spawnTri(60f + rnd.nextFloat() * (W - 120f), -100f)
            }
        }
    }

    // ------------------------------------------------------------------ juice
    private fun addFloat(x: Float, y: Float, text: String, color: Int) {
        floats.add(Floater(x.coerceIn(70f, W - 70f), y, text, color, 1.1f))
    }

    fun burst(x: Float, y: Float, color: Int, n: Int, speed: Float, size: Float) {
        if (parts.size > 600) return
        for (i in 0 until n) {
            val a = rnd.nextFloat() * 6.2832f
            val s = speed * (0.25f + rnd.nextFloat() * 0.75f)
            val life = 0.3f + rnd.nextFloat() * 0.4f
            parts.add(Particle(x, y, cos(a) * s, sin(a) * s, life, life, size * (0.5f + rnd.nextFloat()), color, 3f, 120f))
        }
    }

    private fun spark(x: Float, y: Float, color: Int, n: Int) {
        if (parts.size > 600) return
        for (i in 0 until n) {
            val a = rnd.nextFloat() * 6.2832f
            val s = 60f + rnd.nextFloat() * 160f
            parts.add(Particle(x, y, cos(a) * s, sin(a) * s, 0.25f, 0.25f, 2f, color, 4f, 0f))
        }
    }

    fun railSparks(x: Float, n: Int) {
        if (parts.size > 600) return
        for (i in 0 until n) {
            val dir = if (rnd.nextBoolean()) 1f else -1f
            val life = 0.35f + rnd.nextFloat() * 0.4f
            parts.add(
                Particle(
                    x + (rnd.nextFloat() - 0.5f) * 20f, RAIL_Y + 8f,
                    dir * (80f + rnd.nextFloat() * 380f), -rnd.nextFloat() * 90f,
                    life, life, 2.5f, 0xFFFFA040.toInt(), 2.4f, 160f
                )
            )
        }
    }
}
