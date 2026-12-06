package com.railizer.game

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class Btn(val id: Int, val x: Float, val y: Float, val w: Float, val h: Float, val label: String, val color: Int, val enabled: Boolean = true) {
    fun hit(px: Float, py: Float) = enabled && px >= x && px <= x + w && py >= y && py <= y + h
}

object Layout {
    const val TAB_Y = 190f
    const val ROW_Y0 = 270f
    const val ROW_STEP = 140f
    const val ROW_H = 130f
}

const val C_BG = 0xFF070B1A.toInt()
const val C_CYAN = 0xFF2EEAFF.toInt()
const val C_PINK = 0xFFFF3EA5.toInt()
const val C_ORANGE = 0xFFFF9A2E.toInt()
const val C_GREEN = 0xFF4CFF6A.toInt()
const val C_RED = 0xFFFF3B3B.toInt()
const val C_YELLOW = 0xFFFFD83A.toInt()
const val C_STEEL = 0xFF39435C.toInt()
const val C_WHITE = 0xFFFFFFFF.toInt()

fun fmtTime(t: Float): String {
    val s = t.toInt()
    return (s / 60).toString() + ":" + (if (s % 60 < 10) "0" else "") + (s % 60)
}

class Renderer {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()
    private val rect = RectF()
    private val rnd = Random()
    private val dash = DashPathEffect(floatArrayOf(14f, 10f), 0f)

    private fun col(c: Int, a: Float): Int =
        ((a * 255f).toInt().coerceIn(0, 255) shl 24) or (c and 0xFFFFFF)

    private fun mix(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (((c1 shr 16) and 255) * (1 - k) + ((c2 shr 16) and 255) * k).toInt()
        val g = (((c1 shr 8) and 255) * (1 - k) + ((c2 shr 8) and 255) * k).toInt()
        val b = ((c1 and 255) * (1 - k) + (c2 and 255) * k).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.CENTER) {
        txt.textSize = size
        txt.color = color
        txt.textAlign = align
        c.drawText(s, x, y, txt)
    }

    private fun glowPath(c: Canvas, color: Int, fillA: Float, w: Float = 2.5f) {
        fill.style = Paint.Style.FILL
        fill.color = col(color, fillA)
        c.drawPath(path, fill)
        line.color = col(color, 0.18f)
        line.strokeWidth = w * 3.2f
        c.drawPath(path, line)
        line.color = color
        line.strokeWidth = w
        c.drawPath(path, line)
    }

    private fun glowLine(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, w: Float) {
        line.color = col(color, 0.2f)
        line.strokeWidth = w * 3f
        c.drawLine(x1, y1, x2, y2, line)
        line.color = color
        line.strokeWidth = w
        c.drawLine(x1, y1, x2, y2, line)
    }

    // ------------------------------------------------------------ background
    fun background(c: Canvas, t: Float) {
        c.drawColor(C_BG)
        line.strokeWidth = 1f
        line.color = col(C_CYAN, 0.06f)
        val off = (t * 18f) % 60f
        var y = off - 60f
        while (y < H + 60f) {
            c.drawLine(-400f, y, W + 400f, y, line); y += 60f
        }
        var x = -360f
        while (x < W + 400f) {
            c.drawLine(x, 0f, x, H, line); x += 60f
        }
        fill.style = Paint.Style.FILL
        for (i in 0 until 36) {
            val sx = (i * 97 % 540).toFloat()
            val sy = ((i * 163f + t * (8f + (i % 5) * 7f)) % H)
            fill.color = col(C_WHITE, 0.12f + (i % 4) * 0.06f)
            c.drawCircle(sx, sy, 1.2f + (i % 3) * 0.5f, fill)
        }
    }

    private fun decor(c: Canvas, t: Float) {
        for (i in 0 until 9) {
            val x = 40f + (i * 61f) % (W - 80f)
            val y = ((i * 211f + t * (14f + i * 2f)) % (H + 100f)) - 50f
            val s = 16f + (i % 3) * 6f
            path.reset()
            val rot = t * 0.4f + i
            when (i % 3) {
                0 -> poly(x, y, s, 4, rot + (PI / 4).toFloat())
                1 -> poly(x, y, s, 3, rot)
                else -> poly(x, y, s, 6, rot)
            }
            val color = when (i % 3) { 0 -> enemyColor(EType.SQUARE); 1 -> enemyColor(EType.TRI); else -> enemyColor(EType.HEX) }
            line.color = col(color, 0.35f)
            line.strokeWidth = 2f
            c.drawPath(path, line)
        }
    }

    private fun poly(cx: Float, cy: Float, r: Float, n: Int, rot: Float) {
        for (i in 0 until n) {
            val a = rot + i * 2f * PI.toFloat() / n
            val px = cx + cos(a) * r
            val py = cy + sin(a) * r
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
    }

    // ----------------------------------------------------------------- world
    fun world(c: Canvas, g: Game, t: Float) {
        drawRail(c, g, t)
        for (h in g.hazards) drawHazard(c, h)
        for (s in g.shards) drawShard(c, s, t)
        for (e in g.enemies) if (e.type == EType.TRI && e.state == 1) drawTelegraph(c, e, t)
        for (e in g.enemies) drawEnemy(c, e, t)
        for (b in g.bullets) drawBullet(c, b)
        drawBeams(c, g, t)
        drawShells(c, g)
        drawTurret(c, g, t)
        fill.style = Paint.Style.FILL
        for (p in g.parts) {
            fill.color = col(p.color, (p.life / p.maxLife).coerceIn(0f, 1f))
            c.drawRect(p.x - p.size, p.y - p.size, p.x + p.size, p.y + p.size, fill)
        }
        for (r in g.rings) {
            val k = 1f - r.life / r.maxLife
            line.color = col(r.color, 1f - k)
            line.strokeWidth = 3f
            c.drawCircle(r.x, r.y, 6f + r.r1 * k, line)
        }
        for (a in g.arcs) {
            val seed = a.seed + (t * 25f).toInt()
            if (a.vertical) jag(c, a.x1, a.y1, a.x2, a.y2, seed, 0xFFB65CFF.toInt(), 4f, 14, 16f)
            else jag(c, a.x1, a.y1, a.x2, a.y2, seed, 0xFFE4C8FF.toInt(), 2.5f, 6, 10f)
        }
        for (f in g.floats) {
            text(c, f.text, f.x, f.y, 22f, col(f.color, min(1f, f.life * 2f)))
        }
        if (g.timeScale < 0.6f) {
            fill.color = col(0xFF3355CC.toInt(), (0.6f - g.timeScale) * 0.35f)
            c.drawRect(0f, 0f, W, H, fill)
        }
        if (g.flashRed > 0f) {
            fill.color = col(C_RED, g.flashRed * 0.4f)
            c.drawRect(0f, 0f, W, H, fill)
        }
    }

    private fun jag(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, seed: Int, color: Int, w: Float, segs: Int, amp: Float) {
        rnd.setSeed(seed.toLong())
        path.reset()
        path.moveTo(x1, y1)
        for (i in 1 until segs) {
            val k = i / segs.toFloat()
            path.lineTo(x1 + (x2 - x1) * k + (rnd.nextFloat() - 0.5f) * amp * 2f, y1 + (y2 - y1) * k + (rnd.nextFloat() - 0.5f) * amp * 2f)
        }
        path.lineTo(x2, y2)
        line.color = col(color, 0.25f)
        line.strokeWidth = w * 3f
        c.drawPath(path, line)
        line.color = color
        line.strokeWidth = w
        c.drawPath(path, line)
    }

    private fun drawRail(c: Canvas, g: Game, t: Float) {
        val y = RAIL_Y + 10f
        fill.style = Paint.Style.FILL
        fill.color = C_STEEL
        rect.set(14f, y, W - 14f, y + 16f)
        c.drawRoundRect(rect, 6f, 6f, fill)
        fill.color = 0xFF5B6A8C.toInt()
        c.drawRect(18f, y + 2f, W - 18f, y + 5f, fill)
        fill.color = 0xFF1B2236.toInt()
        var bx = 36f
        while (bx < W - 20f) {
            c.drawCircle(bx, y + 11f, 2.4f, fill); bx += 40f
        }
        // collector bar
        val cl = g.profile.track[TrackMod.COLLECTOR.ordinal]
        if (cl > 0) {
            fill.color = col(0xFFFFE066.toInt(), 0.5f + 0.15f * cl)
            rect.set(24f, y + 18f, W - 24f, y + 22f)
            c.drawRoundRect(rect, 2f, 2f, fill)
        }
        // bumpers
        val bl = g.profile.track[TrackMod.BUMPERS.ordinal]
        if (bl > 0) {
            val pulse = 0.6f + 0.4f * sin(t * 6f)
            for (side in 0..1) {
                val bxx = if (side == 0) 8f else W - 24f
                fill.color = 0xFF2A3350.toInt()
                c.drawRect(bxx, y - 12f, bxx + 16f, y + 20f, fill)
                fill.color = col(0xFFB65CFF.toInt(), pulse)
                c.drawRect(bxx + 3f, y - 8f, bxx + 13f, y + 2f, fill)
            }
        }
    }

    private fun drawTurret(c: Canvas, g: Game, t: Float) {
        val x = g.turretX
        val sink = g.recoil * 7f
        val blink = g.invuln > 0f && ((t * 16f).toInt() % 2 == 0)
        val a = if (blink) 0.35f else 1f
        val y0 = RAIL_Y - 14f + sink
        val module = ModuleType.values()[g.profile.selected]
        // springs
        line.color = col(0xFF9AA6C4.toInt(), a)
        line.strokeWidth = 2.5f
        for (side in 0..1) {
            val sx = x + (if (side == 0) -18f else 18f)
            path.reset()
            path.moveTo(sx, RAIL_Y + 10f)
            for (i in 1..4) path.lineTo(sx + (if (i % 2 == 0) -5f else 5f), RAIL_Y + 10f - (RAIL_Y + 10f - (y0 + 16f)) * i / 4f)
            c.drawPath(path, line)
        }
        // barrels
        val n = if (module == ModuleType.LASER) 2 + g.buffs[Buff.MULTISHOT.ordinal] else 1 + g.buffs[Buff.MULTISHOT.ordinal]
        val len = 26f - g.recoil * 8f
        for (i in 0 until n) {
            val off = (i - (n - 1) / 2f) * (if (module == ModuleType.LASER) 12f else 9f)
            val bw = if (module == ModuleType.SLUG) 9f else 3.5f
            val color = when (module) {
                ModuleType.GATLING -> C_CYAN
                ModuleType.SLUG -> C_ORANGE
                ModuleType.LASER -> C_PINK
            }
            fill.color = col(color, a)
            c.drawRect(x + off - bw, y0 - len, x + off + bw, y0 + 2f, fill)
            fill.color = col(C_WHITE, a * 0.8f)
            c.drawRect(x + off - 1.2f, y0 - len, x + off + 1.2f, y0 - len + 4f, fill)
        }
        // base
        fill.color = col(0xFF2B3552.toInt(), a)
        rect.set(x - 28f, y0, x + 28f, y0 + 16f)
        c.drawRoundRect(rect, 5f, 5f, fill)
        line.color = col(C_CYAN, a)
        line.strokeWidth = 2f
        c.drawRoundRect(rect, 5f, 5f, line)
        // pods
        val pl = g.attach[Attach.PODS.ordinal]
        for (k in 0 until (if (pl > 0) pl + 1 else 0)) {
            val px = g.podX[k]
            path.reset()
            path.moveTo(px, RAIL_Y - 12f)
            path.lineTo(px + 8f, RAIL_Y)
            path.lineTo(px, RAIL_Y + 6f)
            path.lineTo(px - 8f, RAIL_Y)
            path.close()
            glowPath(c, C_GREEN, 0.4f, 2f)
        }
    }

    private fun drawBeams(c: Canvas, g: Game, t: Float) {
        if (g.laserBeams > 0 && g.touching) {
            val y0 = RAIL_Y - 30f
            for (i in 0 until g.laserBeams) {
                val ey = g.laserEnd[i]
                val wob = 1.5f + g.laserRamp * 1.2f + sin(t * 40f + i) * 0.6f
                glowLine(c, g.laserX[i], y0, g.laserX[i], ey, C_PINK, wob)
                line.color = C_WHITE
                line.strokeWidth = 1f
                c.drawLine(g.laserX[i], y0, g.laserX[i], ey, line)
                if (ey > 0f) {
                    fill.color = col(C_WHITE, 0.8f)
                    c.drawCircle(g.laserX[i], ey, 4f + g.laserRamp * 1.5f, fill)
                }
            }
        }
        if (g.railBeamT > 0f) {
            val k = g.railBeamT / 0.25f
            fill.style = Paint.Style.FILL
            fill.color = col(C_CYAN, 0.35f * k)
            c.drawRect(g.railBeamX - g.railBeamW * 1.6f, 0f, g.railBeamX + g.railBeamW * 1.6f, RAIL_Y - 20f, fill)
            fill.color = col(C_WHITE, 0.9f * k)
            c.drawRect(g.railBeamX - g.railBeamW * 0.5f, 0f, g.railBeamX + g.railBeamW * 0.5f, RAIL_Y - 20f, fill)
        }
    }

    private fun drawShells(c: Canvas, g: Game) {
        for (s in g.shells) {
            val k = (s.t / s.dur).coerceIn(0f, 1f)
            val x = s.sx + (s.tx - s.sx) * k
            val y = s.sy + (s.ty - s.sy) * k - sin(k * PI.toFloat()) * 180f
            fill.color = col(0xFFFFA040.toInt(), 1f)
            c.drawCircle(x, y, 6f, fill)
            line.color = col(0xFFFFA040.toInt(), 0.4f)
            line.strokeWidth = 2f
            c.drawCircle(s.tx, s.ty, s.radius * k, line)
        }
    }

    private fun drawBullet(c: Canvas, b: Bullet) {
        val color = when {
            b.kind == 1 -> C_ORANGE
            b.kind == 2 -> 0xFF9CFFB0.toInt()
            b.bounces > 0 -> C_GREEN
            else -> 0xFF9CF4FF.toInt()
        }
        val tx = b.x - b.vx * 0.016f
        val ty = b.y - b.vy * 0.016f
        glowLine(c, tx, ty, b.x, b.y, color, b.r * 1.3f)
    }

    private fun drawHazard(c: Canvas, h: Hazard) {
        path.reset()
        for (i in 0 until 7) {
            val a = h.rot + i * 2f * PI.toFloat() / 7f
            val r = if (i % 2 == 0) 11f else 6f
            val px = h.x + cos(a) * r
            val py = h.y + sin(a) * r
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        glowPath(c, C_RED, 0.5f, 2f)
    }

    private fun drawShard(c: Canvas, s: Shard, t: Float) {
        val color = Buff.values()[s.buff].color
        val r = 9f + sin(t * 8f + s.seed) * 1.5f
        path.reset()
        path.moveTo(s.x, s.y - r * 1.3f)
        path.lineTo(s.x + r, s.y)
        path.lineTo(s.x, s.y + r * 1.3f)
        path.lineTo(s.x - r, s.y)
        path.close()
        glowPath(c, color, 0.6f, 2f)
    }

    private fun drawTelegraph(c: Canvas, e: Enemy, t: Float) {
        val locked = e.st >= 0.6f
        val a = if (locked) 0.9f else 0.35f + 0.25f * sin(t * 30f)
        line.pathEffect = dash
        line.color = col(C_RED, a)
        line.strokeWidth = if (locked) 4f else 2.5f
        c.drawLine(e.x, e.y + e.hh, e.x, RAIL_Y + 8f, line)
        line.pathEffect = null
        if (locked) {
            fill.color = col(C_RED, 0.25f)
            c.drawRect(e.x - 22f, e.y + e.hh, e.x + 22f, RAIL_Y + 8f, fill)
        }
    }

    private fun drawEnemy(c: Canvas, e: Enemy, t: Float) {
        val base = enemyColor(e.type)
        val color = mix(base, C_WHITE, e.flash)
        path.reset()
        when (e.type) {
            EType.SQUARE -> {
                rect.set(e.x - e.hw, e.y - e.hh, e.x + e.hw, e.y + e.hh)
                path.addRoundRect(rect, 5f, 5f, Path.Direction.CW)
            }
            EType.TRI, EType.SMALL -> {
                path.moveTo(e.x - e.hw, e.y - e.hh)
                path.lineTo(e.x + e.hw, e.y - e.hh)
                path.lineTo(e.x, e.y + e.hh)
                path.close()
            }
            EType.HEX -> poly(e.x, e.y, e.hw, 6, 0f)
            EType.BAR -> {
                rect.set(e.x - e.hw, e.y - e.hh, e.x + e.hw, e.y + e.hh)
                path.addRoundRect(rect, 4f, 4f, Path.Direction.CW)
            }
            EType.DRONE -> {
                rect.set(e.x - e.hw, e.y - e.hh, e.x + e.hw, e.y + e.hh)
                path.addOval(rect, Path.Direction.CW)
            }
        }
        glowPath(c, color, 0.22f, 2.5f)
        if (e.type == EType.BAR) {
            fill.color = col(0xFFC8D0E0.toInt(), 0.95f)
            rect.set(e.x - e.hw, e.y + e.hh - 6f, e.x + e.hw, e.y + e.hh + 1f)
            c.drawRoundRect(rect, 2f, 2f, fill)
            line.color = col(0xFF222A40.toInt(), 0.9f)
            line.strokeWidth = 2f
            var hx = e.x - e.hw + 8f
            while (hx < e.x + e.hw - 6f) {
                c.drawLine(hx, e.y + e.hh - 5f, hx + 5f, e.y + e.hh, line); hx += 12f
            }
        }
        if (e.type == EType.DRONE) {
            fill.color = col(if ((t * 6f).toInt() % 2 == 0) C_RED else C_YELLOW, 1f)
            c.drawCircle(e.x, e.y - e.hh - 4f, 4f, fill)
            text(c, "SUPPLY", e.x, e.y + 4f, 12f, col(C_WHITE, 0.9f))
            return
        }
        if (e.slowT > 0f) {
            line.color = col(Buff.CRYO.color, 0.8f)
            line.strokeWidth = 3f
            c.drawPath(path, line)
        }
        val size = when (e.type) { EType.SMALL -> 12f; EType.BAR -> 17f; else -> 18f }
        val ty = when (e.type) { EType.TRI, EType.SMALL -> e.y - e.hh * 0.15f + size * 0.35f; else -> e.y + size * 0.35f }
        text(c, ceil(max(e.hp, 0f)).toInt().toString(), e.x, ty, size, C_WHITE)
    }

    // ------------------------------------------------------------------- HUD
    fun hud(c: Canvas, g: Game, t: Float) {
        fill.style = Paint.Style.FILL
        fill.color = col(0xFF000000.toInt(), 0.35f)
        c.drawRect(0f, 0f, W, 66f, fill)
        // shield pips
        val pips = max(g.maxShield, g.shield)
        for (i in 0 until pips) {
            val px = 22f + i * 24f
            rect.set(px - 9f, 14f, px + 9f, 32f)
            if (i < g.shield) {
                fill.color = if (g.shield <= 1) col(C_RED, 0.9f) else col(C_CYAN, 0.9f)
                c.drawRoundRect(rect, 4f, 4f, fill)
            } else {
                line.color = col(C_CYAN, 0.4f)
                line.strokeWidth = 2f
                c.drawRoundRect(rect, 4f, 4f, line)
            }
        }
        text(c, "SHIELD", 18f, 54f, 13f, col(C_CYAN, 0.7f), Paint.Align.LEFT)
        text(c, fmtTime(g.elapsed), W / 2, 30f, 28f, C_WHITE)
        text(c, g.score.toString(), W / 2, 54f, 18f, col(C_YELLOW, 0.95f))
        text(c, "SCRAP " + g.scrapRun, W - 70f, 30f, 18f, col(C_ORANGE, 0.95f), Paint.Align.RIGHT)
        // pause button
        fill.color = col(C_WHITE, 0.85f)
        c.drawRect(W - 54f, 14f, W - 47f, 40f, fill)
        c.drawRect(W - 40f, 14f, W - 33f, 40f, fill)
        if (g.combo > 1) {
            val mult = 1f + min(g.combo, 40) / 10f
            text(c, "x" + String.format("%.1f", mult) + "  COMBO " + g.combo, W - 70f, 54f, 15f, col(C_PINK, 0.95f), Paint.Align.RIGHT)
        }
        // buff chips
        var cx = 20f
        for (b in Buff.values()) {
            val lv = g.buffs[b.ordinal]
            if (lv <= 0) continue
            fill.color = col(b.color, 0.25f)
            rect.set(cx, 76f, cx + 46f, 100f)
            c.drawRoundRect(rect, 6f, 6f, fill)
            line.color = b.color
            line.strokeWidth = 2f
            c.drawRoundRect(rect, 6f, 6f, line)
            text(c, b.title.substring(0, 2) + lv, cx + 23f, 94f, 15f, b.color)
            cx += 52f
        }
        // attachments
        var ay = 124f
        for (a in Attach.values()) {
            val lv = g.attach[a.ordinal]
            if (lv <= 0 || a == Attach.REPAIR || a == Attach.OVERCHARGE) continue
            text(c, a.title + " L" + lv, 20f, ay, 13f, col(0xFF2EFFB5.toInt(), 0.85f), Paint.Align.LEFT)
            ay += 18f
        }
        // focus meter
        text(c, "FOCUS", 20f, H - 20f, 12f, col(C_CYAN, 0.7f), Paint.Align.LEFT)
        fill.color = col(C_CYAN, 0.2f)
        c.drawRect(72f, H - 30f, 232f, H - 22f, fill)
        fill.color = col(C_CYAN, 0.9f)
        c.drawRect(72f, H - 30f, 72f + 160f * g.focus, H - 22f, fill)
        // drone warning
        if (g.drone == null && g.droneTimer < 4f && g.phase == Phase.RUN && (t * 4f).toInt() % 2 == 0) {
            text(c, "SUPPLY DRONE INBOUND", W / 2, 130f, 18f, col(0xFF2EFFB5.toInt(), 0.95f))
        }
        if (g.phase == Phase.READY) {
            val a = 0.6f + 0.4f * sin(t * 4f)
            text(c, "TOUCH + DRAG TO SLIDE", W / 2, 470f, 28f, col(C_WHITE, a))
            text(c, "HOLD TO FIRE", W / 2, 510f, 22f, col(C_CYAN, a))
            text(c, "LIFT FOR BULLET-TIME", W / 2, 546f, 18f, col(C_PINK, a))
        }
    }

    /** Side-rail readouts drawn in the letterbox margins of wide screens. */
    fun sideRails(c: Canvas, g: Game, margin: Float) {
        val lx = -margin / 2f
        val rx = W + margin / 2f
        text(c, "SCORE", lx, 120f, 15f, col(C_WHITE, 0.6f))
        text(c, g.score.toString(), lx, 150f, 24f, C_YELLOW)
        text(c, "TIME", lx, 210f, 15f, col(C_WHITE, 0.6f))
        text(c, fmtTime(g.elapsed), lx, 240f, 26f, C_WHITE)
        text(c, "COMBO", lx, 300f, 15f, col(C_WHITE, 0.6f))
        text(c, "x" + String.format("%.1f", 1f + min(g.combo, 40) / 10f), lx, 330f, 24f, C_PINK)
        text(c, "SHIELD", rx, 120f, 15f, col(C_WHITE, 0.6f))
        text(c, g.shield.toString() + "/" + g.maxShield, rx, 150f, 24f, C_CYAN)
        text(c, "SCRAP", rx, 210f, 15f, col(C_WHITE, 0.6f))
        text(c, g.scrapRun.toString(), rx, 240f, 24f, C_ORANGE)
        var y = 300f
        for (b in Buff.values()) {
            if (g.buffs[b.ordinal] > 0) {
                text(c, b.title.substring(0, 4) + " " + g.buffs[b.ordinal], rx, y, 15f, b.color); y += 22f
            }
        }
    }

    // ---------------------------------------------------------------- screens
    fun button(c: Canvas, b: Btn) {
        val color = if (b.enabled) b.color else 0xFF556077.toInt()
        fill.style = Paint.Style.FILL
        fill.color = col(color, 0.16f)
        rect.set(b.x, b.y, b.x + b.w, b.y + b.h)
        c.drawRoundRect(rect, 12f, 12f, fill)
        line.color = col(color, 0.25f)
        line.strokeWidth = 9f
        c.drawRoundRect(rect, 12f, 12f, line)
        line.color = color
        line.strokeWidth = 2.5f
        c.drawRoundRect(rect, 12f, 12f, line)
        val size = if (b.h > 70f) 32f else if (b.h > 50f) 24f else 20f
        text(c, b.label, b.x + b.w / 2, b.y + b.h / 2 + size * 0.35f, size, if (b.enabled) C_WHITE else col(C_WHITE, 0.45f))
    }

    private fun dim(c: Canvas, a: Float) {
        fill.style = Paint.Style.FILL
        fill.color = col(0xFF000000.toInt(), a)
        c.drawRect(-400f, -200f, W + 400f, H + 200f, fill)
    }

    fun menu(c: Canvas, p: Profile, btns: List<Btn>, t: Float) {
        decor(c, t)
        text(c, "RAILIZER", W / 2 + 3f, 253f, 78f, col(C_PINK, 0.8f))
        text(c, "RAILIZER", W / 2 - 2f, 248f, 78f, C_CYAN)
        text(c, "SLIDE  .  SHOOT  .  SURVIVE", W / 2, 292f, 18f, col(C_WHITE, 0.7f))
        text(c, "SCRAP " + p.scrap, W / 2, 400f, 30f, C_ORANGE)
        for (b in btns) button(c, b)
        text(c, "BEST " + fmtTime(p.bestTime) + "   SCORE " + p.bestScore + "   RUNS " + p.runs, W / 2, 850f, 17f, col(C_WHITE, 0.6f))
    }

    fun upgrades(c: Canvas, p: Profile, tab: Int, btns: List<Btn>, t: Float) {
        decor(c, t)
        text(c, "WORKSHOP", W / 2, 90f, 50f, C_CYAN)
        text(c, "SCRAP " + p.scrap, W / 2, 140f, 28f, C_ORANGE)
        val rows = when (tab) { 0 -> 4; 1 -> 3; else -> 2 }
        for (i in 0 until rows) {
            val y = Layout.ROW_Y0 + i * Layout.ROW_STEP
            fill.style = Paint.Style.FILL
            fill.color = col(0xFF141C38.toInt(), 0.85f)
            rect.set(20f, y, W - 20f, y + Layout.ROW_H)
            c.drawRoundRect(rect, 10f, 10f, fill)
            val title: String
            val desc: String
            val sub: String
            when (tab) {
                0 -> {
                    val u = ChassisUp.values()[i]
                    title = u.title; desc = u.desc; sub = "LV " + p.chassis[i] + "/" + u.max
                }
                1 -> {
                    val m = ModuleType.values()[i]
                    title = m.title; desc = m.desc
                    sub = if (p.selected == i) "EQUIPPED" else if (p.unlocked[i]) "OWNED" else "LOCKED"
                }
                else -> {
                    val m = TrackMod.values()[i]
                    title = m.title; desc = m.desc; sub = "LV " + p.track[i] + "/" + m.max
                }
            }
            text(c, title, 36f, y + 38f, 24f, C_WHITE, Paint.Align.LEFT)
            text(c, sub, 36f, y + 112f, 18f, col(C_CYAN, 0.9f), Paint.Align.LEFT)
            wrap(c, desc, 36f, y + 66f, 16f, 290f)
        }
        for (b in btns) button(c, b)
    }

    private fun wrap(c: Canvas, s: String, x: Float, y: Float, size: Float, maxW: Float) {
        txt.textSize = size
        val words = s.split(" ")
        var lineStr = ""
        var yy = y
        for (w in words) {
            val trial = if (lineStr.isEmpty()) w else "$lineStr $w"
            if (txt.measureText(trial) > maxW && lineStr.isNotEmpty()) {
                text(c, lineStr, x, yy, size, col(C_WHITE, 0.65f), Paint.Align.LEFT)
                yy += size + 4f
                lineStr = w
            } else lineStr = trial
        }
        if (lineStr.isNotEmpty()) text(c, lineStr, x, yy, size, col(C_WHITE, 0.65f), Paint.Align.LEFT)
    }

    fun pause(c: Canvas, btns: List<Btn>) {
        dim(c, 0.6f)
        text(c, "PAUSED", W / 2, 300f, 60f, C_CYAN)
        for (b in btns) button(c, b)
    }

    fun pick(c: Canvas, g: Game, btns: List<Btn>, t: Float) {
        dim(c, 0.65f)
        text(c, "SUPPLY DROP", W / 2, 150f, 52f, 0xFF2EFFB5.toInt())
        text(c, "CHOOSE AN ATTACHMENT", W / 2, 190f, 20f, col(C_WHITE, 0.7f))
        for ((i, b) in btns.withIndex()) {
            if (i >= g.pickChoices.size) break
            val a = g.pickChoices[i]
            fill.style = Paint.Style.FILL
            fill.color = col(0xFF2EFFB5.toInt(), 0.12f)
            rect.set(b.x, b.y, b.x + b.w, b.y + b.h)
            c.drawRoundRect(rect, 14f, 14f, fill)
            line.color = col(0xFF2EFFB5.toInt(), 0.9f)
            line.strokeWidth = 2.5f
            c.drawRoundRect(rect, 14f, 14f, line)
            text(c, a.title, b.x + 24f, b.y + 54f, 30f, C_WHITE, Paint.Align.LEFT)
            wrap(c, a.desc, b.x + 24f, b.y + 92f, 18f, b.w - 48f)
            val lv = g.attach[a.ordinal]
            if (a != Attach.REPAIR && a != Attach.OVERCHARGE) {
                text(c, if (lv == 0) "NEW" else "LV " + lv + " > " + (lv + 1), b.x + b.w - 24f, b.y + 40f, 18f, C_YELLOW, Paint.Align.RIGHT)
            }
        }
    }

    fun over(c: Canvas, g: Game, btns: List<Btn>, t: Float) {
        dim(c, 0.72f)
        text(c, "BREACHED", W / 2, 190f, 66f, C_RED)
        var y = 270f
        fun row(k: String, v: String, color: Int) {
            text(c, k, 110f, y, 22f, col(C_WHITE, 0.7f), Paint.Align.LEFT)
            text(c, v, W - 110f, y, 24f, color, Paint.Align.RIGHT)
            y += 44f
        }
        row("TIME", fmtTime(g.elapsed), C_WHITE)
        row("KILLS", g.kills.toString(), C_WHITE)
        row("SCORE", g.score.toString(), C_YELLOW)
        row("SCRAP COLLECTED", g.scrapRun.toString(), C_ORANGE)
        row("SURVIVAL BONUS", (g.earned - g.scrapRun).toString(), C_ORANGE)
        row("TOTAL SCRAP", "+" + g.earned, C_GREEN)
        if (g.newBest) text(c, "NEW BEST!", W / 2, y + 12f, 30f, col(C_PINK, 0.6f + 0.4f * sin(t * 6f)))
        for (b in btns) button(c, b)
    }
}
