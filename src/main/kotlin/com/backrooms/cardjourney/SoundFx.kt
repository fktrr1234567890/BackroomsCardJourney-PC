package com.backrooms.cardjourney

import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.math.PI
import kotlin.math.sin

/**
 * 轻量音效合成器：不依赖外部 wav，点击、受伤、怪物吼叫、心跳全部现场合成。
 * 每次播放开一条短 SourceDataLine，daemon 线程，失败静默，不阻塞 UI。
 */
object SoundFx {
    @Volatile var volume: Int = 80

    fun click() = tone(880.0, 0.055, 0.35, 1600.0)
    fun hover() = tone(1320.0, 0.03, 0.12, 900.0)
    fun card() = tone(520.0, 0.08, 0.3, 700.0)
    fun hurt() = sweep(180.0, 70.0, 0.22, 0.5)
    fun roar() = sweep(120.0, 48.0, 0.5, 0.7, noise = 0.35)
    fun heartbeat() = doubleTone(58.0, 0.16, 0.55)
    fun whisper() = noise(0.35, 0.25)

    private fun tone(freq: Double, dur: Double, amp: Double, decayFreq: Double) {
        if (volume <= 0) return
        val rate = 22050
        val n = (rate * dur).toInt()
        val data = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            val env = Math.exp(-t * (decayFreq / 40.0))
            val s = sin(2 * PI * freq * t) * env * amp
            data[i] = (s * Short.MAX_VALUE * (volume / 100.0)).toInt().toShort()
        }
        play(data, rate)
    }

    private fun sweep(from: Double, to: Double, dur: Double, amp: Double, noise: Double = 0.0) {
        if (volume <= 0) return
        val rate = 22050
        val n = (rate * dur).toInt()
        val data = ShortArray(n)
        val rnd = java.util.Random()
        var phase = 0.0
        for (i in 0 until n) {
            val p = i.toDouble() / n
            val f = from + (to - from) * p
            phase += 2 * PI * f / rate
            val env = Math.sin(PI * p).coerceAtLeast(0.0) * (1.0 - p * 0.6)
            var s = sin(phase) * env * amp
            if (noise > 0) s += (rnd.nextDouble() * 2 - 1) * noise * env * 0.6
            data[i] = (s * Short.MAX_VALUE * (volume / 100.0)).toInt().toShort()
        }
        play(data, rate)
    }

    private fun doubleTone(freq: Double, dur: Double, amp: Double) {
        if (volume <= 0) return
        val rate = 22050
        val n = (rate * dur).toInt()
        val data = ShortArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / rate
            val env = Math.exp(-t * 8.0)
            val s = (sin(2 * PI * freq * t) + sin(2 * PI * freq * 1.9 * t) * 0.4) * env * amp
            data[i] = (s * Short.MAX_VALUE * (volume / 100.0)).toInt().toShort()
        }
        play(data, rate)
    }

    private fun noise(dur: Double, amp: Double) {
        if (volume <= 0) return
        val rate = 22050
        val n = (rate * dur).toInt()
        val data = ShortArray(n)
        val rnd = java.util.Random()
        var last = 0.0
        for (i in 0 until n) {
            val p = i.toDouble() / n
            val env = Math.sin(PI * p)
            last = last * 0.7 + (rnd.nextDouble() * 2 - 1) * 0.3
            data[i] = (last * env * amp * Short.MAX_VALUE * (volume / 100.0)).toInt().toShort()
        }
        play(data, rate)
    }

    private fun play(data: ShortArray, rate: Int) {
        Thread {
            try {
                val fmt = AudioFormat(rate.toFloat(), 16, 1, true, false)
                val line = AudioSystem.getSourceDataLine(fmt)
                line.open(fmt, data.size * 2)
                line.start()
                val bytes = ByteArray(data.size * 2)
                for (i in data.indices) {
                    val v = data[i].toInt()
                    bytes[i * 2] = (v and 0xFF).toByte()
                    bytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
                }
                line.write(bytes, 0, bytes.size)
                line.drain()
                line.close()
            } catch (e: Exception) {
            }
        }.apply { isDaemon = true }.start()
    }
}
