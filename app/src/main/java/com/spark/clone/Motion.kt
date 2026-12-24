package com.spark.clone

import android.view.Choreographer
import android.view.animation.PathInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

object Ease {
    val ENTER = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    val EXIT = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)
    val MOVE = PathInterpolator(0.2f, 0f, 0f, 1f)
}

class Spring(private val onUpdate: (Float) -> Unit, private val onEnd: () -> Unit) : Choreographer.FrameCallback {
    var running = false
        private set
    private val choreographer = Choreographer.getInstance()
    private var target = 0f
    private var x0 = 0f
    private var v0 = 0f
    private var omega = 1f
    private var zeta = 1f
    private var posEps = 0.001f
    private var velEps = 0.01f
    private var startNanos = 0L
    private var generation = 0

    fun start(from: Float, to: Float, velocity: Float, stiffness: Float, dampingRatio: Float, posThreshold: Float, velThreshold: Float) {
        cancel()
        generation++
        target = to
        x0 = from - to
        v0 = velocity
        omega = sqrt(stiffness)
        zeta = dampingRatio
        posEps = posThreshold
        velEps = velThreshold
        startNanos = System.nanoTime()
        running = true
        choreographer.postFrameCallback(this)
    }

    fun cancel() {
        generation++
        if (!running) return
        running = false
        choreographer.removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        var t = (frameTimeNanos - startNanos) / 1_000_000_000f
        if (t < 0f) t = 0f
        val x: Float
        val v: Float
        if (zeta >= 0.999f) {
            val b = v0 + omega * x0
            val e = exp(-omega * t)
            x = (x0 + b * t) * e
            v = (v0 - omega * b * t) * e
        } else {
            val wd = omega * sqrt(1f - zeta * zeta)
            val zw = zeta * omega
            val c2 = (v0 + zw * x0) / wd
            val e = exp(-zw * t)
            val cs = cos(wd * t)
            val sn = sin(wd * t)
            x = e * (x0 * cs + c2 * sn)
            v = e * ((-zw * x0 + wd * c2) * cs + (-zw * c2 - wd * x0) * sn)
        }
        val gen = generation
        if ((abs(x) < posEps && abs(v) < velEps) || t > 3f) {
            running = false
            onUpdate(target)
            onEnd()
            return
        }
        onUpdate(target + x)
        if (running && gen == generation) choreographer.postFrameCallback(this)
    }
}
