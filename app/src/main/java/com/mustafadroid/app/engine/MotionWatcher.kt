package com.mustafadroid.app.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.sqrt

/** Sallama, ters çevirme ve yakınlık. [emit] türü ve yeni durumu alır. */
class MotionWatcher(context: Context, private val emit: (String, String) -> Unit) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private var active = emptySet<String>()
    private var peaks = ArrayDeque<Long>()
    private var quietUntil = 0L

    @Synchronized fun watch(types: Set<String>) {
        if (types == active) return
        manager.unregisterListener(this)
        active = types
        if ("shake" in types || "flip" in types) listen(Sensor.TYPE_ACCELEROMETER)
        if ("proximity" in types) listen(Sensor.TYPE_PROXIMITY)
        if ("light" in types) listen(Sensor.TYPE_LIGHT)
    }

    private fun listen(type: Int) {
        val sensor = manager.getDefaultSensor(type)
        if (sensor == null || !manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI))
            Engine.store.addLog("Telefonda gerekli algılayıcı bulunamadı")
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_PROXIMITY) {
            emit("proximity", if (e.values[0] < minOf(e.sensor.maximumRange, 5f)) "near" else "far")
            return
        }
        if (e.sensor.type == Sensor.TYPE_LIGHT) { emit("light", e.values[0].toLong().toString()); return }
        val (x, y, z) = e.values
        if ("flip" in active) {
            // Aradaki eğik konumlar olay üretmez.
            if (z < -8.5f) emit("flip", "down") else if (z > 8.5f) emit("flip", "up")
        }
        if ("shake" in active) shake(sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH)
    }

    /** Bir saniye içinde, araları en az 100 ms olan üç güçlü hareket sallama sayılır. */
    private fun shake(force: Float) {
        val now = SystemClock.elapsedRealtime()
        if (force < 2.2f || now < quietUntil || peaks.lastOrNull()?.let { now - it < 100 } == true) return
        peaks.addLast(now)
        while (now - peaks.first() > 1000) peaks.removeFirst()
        if (peaks.size >= 3) { peaks.clear(); quietUntil = now + 2000; emit("shake", "") }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
