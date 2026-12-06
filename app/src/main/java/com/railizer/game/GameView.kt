package com.railizer.game

import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import java.util.Random
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.min

enum class Screen { MENU, UPGRADES, PLAYING, PAUSED, PICK, OVER }

class GameView(ctx: Context, private val onExit: () -> Unit) :
    SurfaceView(ctx), SurfaceHolder.Callback, Runnable, Events {

    private class Ev(val type: Int, val x: Float, val y: Float)

    private val prefs = ctx.getSharedPreferences("railizer", Context.MODE_PRIVATE)
    private val profile: Profile = Profile.parse(prefs.getString("profile", null))
    private val fx = SoundFx(ctx.applicationContext)
    private val renderer = Renderer()
    private val queue = ConcurrentLinkedQueue<Ev>()
    private val rnd = Random()

    private var thread: Thread? = null
    @Volatile private var running = false

    // touched only from the game thread (or while it is stopped)
    private var screen = Screen.MENU
    private var game: Game? = null
    private var tab = 0
    private var buttons: List<Btn> = emptyList()
    private var t = 0f
    private var overT = 0f
    private var lastX = 0f
    private var scale = 1f
    private var offX = 0f
    private var offY = 0f
    private var vw = 0
    private var vh = 0

    init {
        holder.addCallback(this)
        keepScreenOn = true
        isFocusable = true
    }

    // ------------------------------------------------------------- lifecycle
    override fun surfaceCreated(h: SurfaceHolder) {
        startThread()
        if (profile.sound) fx.startMusic()
    }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hh: Int) {
        vw = w
        vh = hh
        scale = min(w / W, hh / H)
        offX = (w - W * scale) / 2f
        offY = (hh - H * scale) / 2f
    }

    override fun surfaceDestroyed(h: SurfaceHolder) {
        stopThread()
        if (screen == Screen.PLAYING) {
            game?.touchUp()
            screen = Screen.PAUSED
        }
        save()
        fx.stopMusic()
    }

    fun onActivityResume() {
        if (profile.sound && holder.surface.isValid) fx.startMusic()
    }

    fun onActivityPause() {
        fx.stopMusic()
        save()
    }

    fun destroy() {
        stopThread()
        fx.release()
    }

    fun back() {
        queue.add(Ev(11, 0f, 0f))
    }

    private fun startThread() {
        if (running) return
        running = true
        thread = Thread(this, "railizer-loop").also { it.start() }
    }

    private fun stopThread() {
        running = false
        try {
            thread?.join(1500)
        } catch (e: InterruptedException) {
        }
        thread = null
    }

    private fun save() {
        prefs.edit().putString("profile", profile.serialize()).apply()
    }

    // ---------------------------------------------------------------- events
    override fun sfx(id: Sfx, rate: Float, vol: Float) {
        if (profile.sound) fx.play(id, rate, vol)
    }

    override fun haptic(strong: Boolean) {
        post {
            performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> queue.add(Ev(0, e.getX(0), e.getY(0)))
            MotionEvent.ACTION_MOVE -> queue.add(Ev(1, e.getX(0), e.getY(0)))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> queue.add(Ev(2, e.getX(0), e.getY(0)))
        }
        return true
    }

    private fun handle(ev: Ev) {
        if (ev.type == 11) {
            handleBack()
            return
        }
        val vx = (ev.x - offX) / scale
        val vy = (ev.y - offY) / scale
        when (screen) {
            Screen.PLAYING -> {
                val g = game ?: return
                when (ev.type) {
                    0 -> {
                        if (vx > W - 80f && vy < 70f) {
                            g.touchUp()
                            screen = Screen.PAUSED
                            return
                        }
                        g.touchDown()
                        lastX = ev.x
                    }
                    1 -> if (g.touching) {
                        g.moveBy((ev.x - lastX) / scale * g.slideGain)
                        lastX = ev.x
                        g.edge = when {
                            vx < 36f -> -(1f - vx / 36f).coerceIn(0f, 1f)
                            vx > W - 36f -> ((vx - (W - 36f)) / 36f).coerceIn(0f, 1f)
                            else -> 0f
                        }
                    }
                    2 -> g.touchUp()
                }
            }
            Screen.PICK -> if (ev.type == 2) {
                for (b in buttons) if (b.hit(vx, vy)) {
                    game?.pick(b.id - 50)
                    screen = Screen.PLAYING
                    break
                }
            }
            else -> if (ev.type == 2) {
                for (b in buttons) if (b.hit(vx, vy)) {
                    onButton(b.id)
                    break
                }
            }
        }
    }

    private fun handleBack() {
        when (screen) {
            Screen.PLAYING -> { game?.touchUp(); screen = Screen.PAUSED }
            Screen.PAUSED -> screen = Screen.PLAYING
            Screen.UPGRADES, Screen.OVER -> screen = Screen.MENU
            Screen.MENU -> post { onExit() }
            Screen.PICK -> {}
        }
    }

    private fun startRun() {
        game = Game(profile, this)
        screen = Screen.PLAYING
        overT = 0f
    }

    private fun onButton(id: Int) {
        sfx(Sfx.UI, 1f, 0.6f)
        when (id) {
            1, 8 -> startRun()
            2 -> { screen = Screen.UPGRADES }
            3 -> {
                profile.sound = !profile.sound
                if (profile.sound) fx.startMusic() else fx.stopMusic()
                save()
            }
            4, 9 -> screen = Screen.MENU
            6 -> screen = Screen.PLAYING
            7 -> { game = null; screen = Screen.MENU }
            10, 11, 12 -> tab = id - 10
            in 20..23 -> {
                val u = ChassisUp.values()[id - 20]
                val lv = profile.chassis[u.ordinal]
                val cost = upgradeCost(u.base, lv)
                if (lv < u.max && profile.scrap >= cost) {
                    profile.scrap -= cost
                    profile.chassis[u.ordinal]++
                    save()
                    sfx(Sfx.PICKUP, 1f, 0.7f)
                }
            }
            in 30..32 -> {
                val i = id - 30
                val m = ModuleType.values()[i]
                if (profile.unlocked[i]) {
                    profile.selected = i
                } else if (profile.scrap >= m.cost) {
                    profile.scrap -= m.cost
                    profile.unlocked[i] = true
                    profile.selected = i
                    sfx(Sfx.PICKUP, 1f, 0.7f)
                }
                save()
            }
            in 40..41 -> {
                val u = TrackMod.values()[id - 40]
                val lv = profile.track[u.ordinal]
                val cost = upgradeCost(u.base, lv)
                if (lv < u.max && profile.scrap >= cost) {
                    profile.scrap -= cost
                    profile.track[u.ordinal]++
                    save()
                    sfx(Sfx.PICKUP, 1f, 0.7f)
                }
            }
        }
    }

    // ------------------------------------------------------------------ loop
    override fun run() {
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            val dt = min(0.1f, (now - last) / 1e9f)
            last = now
            while (true) {
                val ev = queue.poll() ?: break
                handle(ev)
            }
            step(dt)
            var c: Canvas? = null
            try {
                c = if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas()
                if (c != null) drawFrame(c)
            } catch (e: Exception) {
                // surface went away mid-frame
            } finally {
                if (c != null) {
                    try { holder.unlockCanvasAndPost(c) } catch (e: Exception) { }
                }
            }
            val spent = (System.nanoTime() - now) / 1_000_000L
            if (spent < 16L) {
                try { Thread.sleep(16L - spent) } catch (e: InterruptedException) { }
            }
        }
    }

    private fun step(dt: Float) {
        t += dt
        val g = game
        when (screen) {
            Screen.PLAYING -> if (g != null) {
                g.update(dt)
                if (g.phase == Phase.PICK) screen = Screen.PICK
                else if (g.phase == Phase.OVER) {
                    screen = Screen.OVER
                    overT = 0f
                    save()
                }
            }
            Screen.PICK -> g?.update(dt)
            Screen.OVER -> { g?.update(dt); overT += dt }
            else -> {}
        }
        buttons = buildButtons()
    }

    private fun buildButtons(): List<Btn> {
        val l = ArrayList<Btn>()
        when (screen) {
            Screen.MENU -> {
                l.add(Btn(1, 120f, 480f, 300f, 84f, "PLAY", C_CYAN))
                l.add(Btn(2, 120f, 590f, 300f, 70f, "WORKSHOP", C_PINK))
                l.add(Btn(3, 120f, 680f, 300f, 60f, if (profile.sound) "SOUND: ON" else "SOUND: OFF", C_YELLOW))
            }
            Screen.UPGRADES -> {
                val names = arrayOf("CHASSIS", "MODULES", "TRACK")
                for (i in 0..2) l.add(Btn(10 + i, 24f + 168f * i, Layout.TAB_Y, 156f, 52f, names[i], if (tab == i) C_CYAN else 0xFF556077.toInt()))
                val rows = when (tab) { 0 -> 4; 1 -> 3; else -> 2 }
                for (i in 0 until rows) {
                    val y = Layout.ROW_Y0 + i * Layout.ROW_STEP + 37f
                    when (tab) {
                        0 -> {
                            val u = ChassisUp.values()[i]
                            val lv = profile.chassis[i]
                            val cost = upgradeCost(u.base, lv)
                            if (lv >= u.max) l.add(Btn(20 + i, 366f, y, 140f, 56f, "MAX", C_GREEN, false))
                            else l.add(Btn(20 + i, 366f, y, 140f, 56f, "BUY $cost", C_ORANGE, profile.scrap >= cost))
                        }
                        1 -> {
                            val m = ModuleType.values()[i]
                            if (profile.selected == i) l.add(Btn(30 + i, 366f, y, 140f, 56f, "EQUIPPED", C_GREEN, false))
                            else if (profile.unlocked[i]) l.add(Btn(30 + i, 366f, y, 140f, 56f, "EQUIP", C_CYAN))
                            else l.add(Btn(30 + i, 366f, y, 140f, 56f, "BUY ${m.cost}", C_ORANGE, profile.scrap >= m.cost))
                        }
                        else -> {
                            val u = TrackMod.values()[i]
                            val lv = profile.track[i]
                            val cost = upgradeCost(u.base, lv)
                            if (lv >= u.max) l.add(Btn(40 + i, 366f, y, 140f, 56f, "MAX", C_GREEN, false))
                            else l.add(Btn(40 + i, 366f, y, 140f, 56f, "BUY $cost", C_ORANGE, profile.scrap >= cost))
                        }
                    }
                }
                l.add(Btn(4, 120f, 860f, 300f, 64f, "BACK", C_PINK))
            }
            Screen.PAUSED -> {
                l.add(Btn(6, 120f, 400f, 300f, 80f, "RESUME", C_CYAN))
                l.add(Btn(7, 120f, 510f, 300f, 70f, "QUIT RUN", C_PINK))
            }
            Screen.PICK -> {
                for (i in 0 until 3) l.add(Btn(50 + i, 40f, 240f + i * 190f, 460f, 170f, "", C_GREEN))
            }
            Screen.OVER -> if (overT > 0.9f) {
                l.add(Btn(8, 120f, 640f, 300f, 80f, "RETRY", C_CYAN))
                l.add(Btn(2, 120f, 740f, 300f, 64f, "WORKSHOP", C_PINK))
                l.add(Btn(9, 120f, 824f, 300f, 56f, "MENU", C_YELLOW))
            }
            else -> {}
        }
        return l
    }

    private fun drawFrame(c: Canvas) {
        c.drawColor(0xFF000000.toInt())
        c.save()
        c.translate(offX, offY)
        c.scale(scale, scale)
        renderer.background(c, t)
        val g = game
        val margin = offX / scale
        when (screen) {
            Screen.MENU -> renderer.menu(c, profile, buttons, t)
            Screen.UPGRADES -> renderer.upgrades(c, profile, tab, buttons, t)
            else -> if (g != null) {
                c.save()
                if (g.shake > 0f) c.translate((rnd.nextFloat() - 0.5f) * g.shake, (rnd.nextFloat() - 0.5f) * g.shake)
                renderer.world(c, g, t)
                c.restore()
                renderer.hud(c, g, t)
                if (margin >= 70f) renderer.sideRails(c, g, margin)
                when (screen) {
                    Screen.PAUSED -> renderer.pause(c, buttons)
                    Screen.PICK -> renderer.pick(c, g, buttons, t)
                    Screen.OVER -> renderer.over(c, g, buttons, t)
                    else -> {}
                }
            }
        }
        c.restore()
    }
}
