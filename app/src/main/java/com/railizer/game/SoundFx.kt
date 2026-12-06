package com.railizer.game

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * All audio is synthesized in code at startup (no external asset files, nothing to license).
 * Sound effects go through SoundPool so playback rate can be pitch-shifted for the
 * hit-combo musical scale; the music is a looping AudioTrack.
 */
class SoundFx(private val ctx: Context) {
    private val SR = 22050
    private var pool: SoundPool? = null
    private val ids = IntArray(Sfx.values().size)
    private var track: AudioTrack? = null
    private var musicWanted = false

    init {
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val sp = SoundPool.Builder().setMaxStreams(14).setAudioAttributes(attrs).build()
            pool = sp
            for (s in Sfx.values()) {
                val data = synth(s)
                val f = File(ctx.cacheDir, "sfx_" + s.name.lowercase() + ".wav")
                writeWav(f, data)
                ids[s.ordinal] = sp.load(f.absolutePath, 1)
            }
        } catch (e: Exception) {
            pool = null
        }
    }

    fun play(s: Sfx, rate: Float, vol: Float) {
        val sp = pool ?: return
        val id = ids[s.ordinal]
        if (id == 0) return
        val v = vol.coerceIn(0f, 1f)
        sp.play(id, v, v, 1, 0, rate.coerceIn(0.5f, 2f))
    }

    // ------------------------------------------------------------------ music
    fun startMusic() {
        musicWanted = true
        try {
            var t = track
            if (t == null) {
                val data = synthMusic()
                val bytes = data.size * 2
                t = AudioTrack(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build(),
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                    bytes, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE
                )
                t.write(data, 0, data.size)
                t.setLoopPoints(0, data.size, -1)
                t.setVolume(0.32f)
                track = t
            }
            if (t.playState != AudioTrack.PLAYSTATE_PLAYING) t.play()
        } catch (e: Exception) {
            track = null
        }
    }

    fun stopMusic() {
        musicWanted = false
        try {
            track?.pause()
        } catch (e: Exception) {
        }
    }

    fun release() {
        try {
            track?.release()
            pool?.release()
        } catch (e: Exception) {
        }
        track = null
        pool = null
    }

    // ---------------------------------------------------------------- synth
    private fun tone(
        dur: Float, f0: Float, f1: Float, shape: Int = 0,
        decay: Float = 4f, noise: Float = 0f, vol: Float = 0.8f
    ): ShortArray {
        val n = (dur * SR).toInt()
        val out = ShortArray(n)
        var ph = 0.0
        val rnd = Random(7)
        for (i in 0 until n) {
            val k = i / n.toDouble()
            val f = f0 + (f1 - f0) * k
            ph += 2.0 * PI * f / SR
            val s = when (shape) {
                1 -> if (sin(ph) > 0) 1.0 else -1.0
                2 -> 2.0 * ((ph / (2.0 * PI)) % 1.0) - 1.0
                else -> sin(ph)
            }
            val nz = (rnd.nextDouble() * 2.0 - 1.0) * noise
            val env = exp(-decay * k) * min(1.0, i / (SR * 0.003))
            val v = (s * (1.0 - noise) + nz) * env * vol
            out[i] = (v.coerceIn(-1.0, 1.0) * 32000.0).toInt().toShort()
        }
        return out
    }

    private fun concat(vararg parts: ShortArray): ShortArray {
        val total = parts.sumOf { it.size }
        val out = ShortArray(total)
        var o = 0
        for (p in parts) {
            System.arraycopy(p, 0, out, o, p.size)
            o += p.size
        }
        return out
    }

    private fun synth(s: Sfx): ShortArray = when (s) {
        Sfx.SHOOT -> tone(0.06f, 900f, 300f, 1, 5f, 0.1f, 0.35f)
        Sfx.SLUG -> tone(0.22f, 180f, 50f, 2, 4f, 0.25f, 0.9f)
        Sfx.HIT -> tone(0.07f, 520f, 520f, 0, 5f, 0f, 0.7f)
        Sfx.THUMP -> tone(0.2f, 110f, 38f, 0, 5f, 0.05f, 1f)
        Sfx.PICKUP -> concat(tone(0.05f, 660f, 660f, 0, 3f), tone(0.05f, 880f, 880f, 0, 3f), tone(0.09f, 1320f, 1320f, 0, 4f))
        Sfx.HURT -> tone(0.35f, 200f, 60f, 2, 3f, 0.5f, 0.9f)
        Sfx.DRONE -> concat(tone(0.1f, 600f, 600f, 0, 2f), tone(0.1f, 800f, 800f, 0, 2f), tone(0.1f, 600f, 600f, 0, 2f), tone(0.1f, 800f, 800f, 0, 3f))
        Sfx.DRONE_DOWN -> concat(
            tone(0.06f, 523f, 523f, 0, 2f), tone(0.06f, 659f, 659f, 0, 2f),
            tone(0.06f, 784f, 784f, 0, 2f), tone(0.06f, 1047f, 1047f, 0, 2f), tone(0.16f, 1319f, 1319f, 0, 4f)
        )
        Sfx.UI -> tone(0.05f, 1000f, 1000f, 0, 6f, 0f, 0.6f)
        Sfx.RAILGUN -> tone(0.35f, 1400f, 120f, 2, 5f, 0.15f, 0.9f)
        Sfx.MORTAR -> tone(0.18f, 260f, 90f, 0, 6f, 0.3f, 0.8f)
        Sfx.BOOM -> tone(0.45f, 120f, 30f, 0, 3f, 0.8f, 1f)
        Sfx.ZAP -> tone(0.12f, 1800f, 300f, 1, 6f, 0.5f, 0.5f)
        Sfx.OVER -> tone(1.0f, 400f, 60f, 2, 2f, 0.1f, 0.8f)
        Sfx.BUMPER -> tone(0.3f, 300f, 1500f, 1, 3f, 0.3f, 0.8f)
        Sfx.CRYO -> tone(0.1f, 2200f, 1600f, 0, 6f, 0.1f, 0.4f)
    }

    /** Dark A-minor loop: kick, hats, saw bass, plucked arpeggio. 32 eighth-notes @ 138 bpm. */
    private fun synthMusic(): ShortArray {
        val bpm = 138.0
        val step = 60.0 / bpm / 2.0
        val stepSamples = (step * SR).toInt()
        val steps = 32
        val n = stepSamples * steps
        val mix = FloatArray(n)
        val rnd = Random(3)
        val bass = doubleArrayOf(55.0, 55.0, 43.65, 49.0)
        val arp = doubleArrayOf(220.0, 261.63, 329.63, 392.0, 329.63, 261.63, 293.66, 329.63)
        for (st in 0 until steps) {
            val base = st * stepSamples
            // kick on every beat
            if (st % 2 == 0) {
                for (i in 0 until (0.16 * SR).toInt()) {
                    val k = i / (0.16 * SR)
                    val f = 120.0 * (1.0 - k) + 42.0 * k
                    mix[(base + i) % n] += (sin(2.0 * PI * f * i / SR) * exp(-5.0 * k) * 0.7).toFloat()
                }
            }
            // off-beat hat
            if (st % 2 == 1) {
                for (i in 0 until (0.04 * SR).toInt()) {
                    val k = i / (0.04 * SR)
                    mix[(base + i) % n] += ((rnd.nextDouble() * 2 - 1) * exp(-6.0 * k) * 0.12).toFloat()
                }
            }
            // bass: one note per 8 steps, pulsing eighths
            val bf = bass[(st / 8) % 4]
            val len = (step * 0.9 * SR).toInt()
            for (i in 0 until len) {
                val k = i / len.toDouble()
                val saw = 2.0 * ((bf * i / SR) % 1.0) - 1.0
                mix[(base + i) % n] += (saw * exp(-2.5 * k) * 0.22).toFloat()
            }
            // arpeggio pluck
            val af = arp[st % arp.size] * (if ((st / 8) % 4 == 2) 0.8 else 1.0)
            val alen = (step * 1.6 * SR).toInt()
            for (i in 0 until alen) {
                val k = i / alen.toDouble()
                val sq = if (sin(2.0 * PI * af * i / SR) > 0) 1.0 else -1.0
                mix[(base + i) % n] += (sq * exp(-6.0 * k) * 0.07).toFloat()
            }
        }
        val out = ShortArray(n)
        for (i in 0 until n) out[i] = (mix[i].coerceIn(-1f, 1f) * 30000f).toInt().toShort()
        return out
    }

    private fun writeWav(f: File, data: ShortArray) {
        val bytes = data.size * 2
        val bb = java.nio.ByteBuffer.allocate(44 + bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
        bb.putInt(SR).putInt(SR * 2).putShort(2).putShort(16)
        bb.put("data".toByteArray()).putInt(bytes)
        for (s in data) bb.putShort(s)
        FileOutputStream(f).use { it.write(bb.array()) }
    }
}
