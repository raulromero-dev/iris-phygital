package app.phygital

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

// Phone motion for the room-map walk (Walk.kt). Neither sensor needs a permission.
//
// Heading: the *game* rotation vector (gyroscope + accelerometer, no compass).
// Its north is arbitrary, but turns are accurate to a few degrees over a minute
// and steel or electronics don't bend it the way they bend the compass, which
// is what a room sweep needs: "how far have I turned" and "which way am I
// walking relative to when I started". Falls back to the normal rotation vector.
//
// Steps: our own peak detector on the accelerometer instead of Android's step
// detector, which needs the ACTIVITY_RECOGNITION permission and reports steps late.
class Motion(ctx: Context) : SensorEventListener {
    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rot: Sensor? = sm.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        ?: sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val acc: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val r = FloatArray(9)
    private var last: Float? = null
    private var unwrapped = 0f

    // step detector (UNCALIBRATED starting values: check against counted steps)
    private var gravity = SensorManager.GRAVITY_EARTH
    private var smooth = 0f
    private var armed = true
    private var lastStep = 0L
    private val STEP_UP = 1.2f       // m/s² above gravity: a footfall
    private val STEP_DOWN = 0.2f     // must drop below this before the next one counts
    private val STEP_MIN_MS = 300L   // no one walks faster than ~3 steps a second

    fun start() {
        Walk.hasRotation.value = rot != null
        rot?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        acc?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() { sm.unregisterListener(this); last = null }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    override fun onSensorChanged(e: SensorEvent) {
        val now = System.currentTimeMillis()
        when (e.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR, Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(r, e.values)
                // "Forward" = where the user faces. Held flat, that's the top edge of the
                // phone (device Y); held upright, it's out of the back (device −Z). Blend
                // by how upright the phone is, so the heading doesn't jump in between.
                // r is row-major: device axis k in world coordinates is column k.
                val up = abs(r[7]).coerceIn(0f, 1f)
                val fx = r[1] * (1 - up) - r[2] * up
                val fy = r[4] * (1 - up) - r[5] * up
                if (hypot(fx, fy) < 0.2f) return              // pointing at the floor or ceiling
                val h = Math.toDegrees(atan2(fx, fy).toDouble()).toFloat()   // clockwise from the sensor's north
                val p = last
                unwrapped = if (p == null) h else unwrapped + norm180(h - p)  // keep counting past ±180°
                last = h
                Walk.onYaw(unwrapped, now)
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val m = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                gravity += 0.02f * (m - gravity)               // slow: follows gravity and tilt
                smooth += 0.3f * ((m - gravity) - smooth)      // fast: one bump per footfall
                if (armed && smooth > STEP_UP && now - lastStep > STEP_MIN_MS) {
                    armed = false; lastStep = now; Walk.onStep()
                } else if (!armed && smooth < STEP_DOWN) armed = true
            }
        }
    }
}
