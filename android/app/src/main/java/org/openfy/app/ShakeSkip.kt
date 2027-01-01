package org.openfy.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.media3.common.Player
import kotlin.math.sqrt

internal class ShakeSkip(context: Context, private val player: Player) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private var peak = 0L
    private var cooldownUntil = 0L
    private var listening = false
    private var armed = true

    fun enable(enabled: Boolean) {
        listening = false
        sensors?.unregisterListener(this)
        peak = 0L
        armed = true
        if (!enabled) return
        val sensor = sensors?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        listening = sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!listening) return
        val (x, y, z) = event.values
        val force = sqrt(x*x + y*y + z*z) / SensorManager.GRAVITY_EARTH
        val now = event.timestamp / 1_000_000L
        if (force < 1.4f) armed = true
        if (!armed || force < 2.4f || now < cooldownUntil) return
        armed = false
        if (peak == 0L || now - peak > 550) {
            peak = now
            return
        }
        if (now - peak < 80) return
        peak = 0L
        cooldownUntil = now + 1500
        if (player.isPlaying && player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT) &&
            player.hasNextMediaItem()) player.seekToNext()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
