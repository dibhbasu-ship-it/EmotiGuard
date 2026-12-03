package com.example.emotiguard

import java.util.EnumMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Turns MediaPipe blendshape scores + the facial transformation matrix into the app's Features.
 * Supports a neutral-face calibration: resting values are subtracted so thresholds work across people.
 */
class FeatureExtractor(private val alpha: Float = 0.4f) {

    private val blendKeys = listOf(
        "jawOpen", "mouthSmileLeft", "mouthSmileRight", "mouthFrownLeft", "mouthFrownRight",
        "mouthPucker", "mouthPressLeft", "mouthPressRight", "mouthStretchLeft", "mouthStretchRight",
        "browInnerUp", "browOuterUpLeft", "browOuterUpRight", "browDownLeft", "browDownRight",
        "eyeWideLeft", "eyeWideRight", "eyeBlinkLeft", "eyeBlinkRight", "eyeSquintLeft", "eyeSquintRight"
    )
    private val angleKeys = listOf("yaw", "pitch", "roll")

    private val smoothed = EnumMap<Feature, Float>(Feature::class.java)
    private var baseline: Map<String, Float>? = null
    private val calibSamples = mutableListOf<Map<String, Float>>()
    private var calibEnd = 0L

    private var lastPose: FloatArray? = null
    private var lastPoseTs = 0L
    private var movement = 0f
    private var lastFaceTs = 0L

    @get:Synchronized
    val isCalibrating get() = calibEnd > 0L
    @get:Synchronized
    val isCalibrated get() = baseline != null

    @Synchronized
    fun startCalibration(now: Long, durationMs: Long = 2500) {
        calibSamples.clear()
        calibEnd = now + durationMs
    }

    @Synchronized
    fun update(blend: Map<String, Float>?, matrix: FloatArray?, now: Long): Map<Feature, Float> {
        if (lastFaceTs == 0L) lastFaceTs = now
        val out = EnumMap<Feature, Float>(Feature::class.java)

        if (blend == null) {
            Feature.values().forEach { out[it] = 0f }
            out[Feature.NO_FACE] = (now - lastFaceTs) / 1000f
            lastPose = null
            movement = 0f
            smoothed.clear()
            return out
        }
        lastFaceTs = now

        // 1) Raw values
        val raw = HashMap<String, Float>()
        blendKeys.forEach { raw[it] = blend[it] ?: 0f }
        val pose = matrix?.let { headPose(it) } ?: floatArrayOf(0f, 0f, 0f)
        raw["yaw"] = pose[0]; raw["pitch"] = pose[1]; raw["roll"] = pose[2]

        // Head movement speed (deg/s), independent of calibration
        lastPose?.let { p ->
            val dt = (now - lastPoseTs) / 1000f
            if (dt > 0f) {
                val d = sqrt((pose[0] - p[0]).sq() + (pose[1] - p[1]).sq() + (pose[2] - p[2]).sq())
                movement = 0.7f * movement + 0.3f * (d / dt)
            }
        }
        lastPose = pose; lastPoseTs = now

        // 2) Calibration
        if (calibEnd > 0L) {
            calibSamples += raw
            if (now >= calibEnd && calibSamples.isNotEmpty()) {
                baseline = raw.keys.associateWith { k -> calibSamples.map { it[k] ?: 0f }.average().toFloat() }
                calibEnd = 0L
            }
        }

        // 3) Subtract neutral baseline
        val base = baseline
        val c = HashMap<String, Float>()
        for ((k, v) in raw) {
            val b = base?.get(k) ?: 0f
            c[k] = if (k in angleKeys) v - b else max(0f, v - b)
        }
        fun g(k: String) = c[k] ?: 0f
        fun avg(a: String, b: String) = (g(a) + g(b)) / 2f

        // 4) Features
        out[Feature.MOUTH_OPEN] = g("jawOpen")
        out[Feature.SMILE] = avg("mouthSmileLeft", "mouthSmileRight")
        out[Feature.FROWN] = avg("mouthFrownLeft", "mouthFrownRight")
        out[Feature.LIP_PUCKER] = g("mouthPucker")
        out[Feature.LIP_PRESS] = avg("mouthPressLeft", "mouthPressRight")
        out[Feature.BROW_RAISE] = max(g("browInnerUp"), avg("browOuterUpLeft", "browOuterUpRight"))
        out[Feature.BROW_FURROW] = avg("browDownLeft", "browDownRight")
        out[Feature.EYES_WIDE] = avg("eyeWideLeft", "eyeWideRight")
        out[Feature.EYES_CLOSED] = avg("eyeBlinkLeft", "eyeBlinkRight")
        out[Feature.HEAD_TURN] = abs(g("yaw"))
        out[Feature.HEAD_NOD] = abs(g("pitch"))
        out[Feature.HEAD_TILT] = abs(g("roll"))
        out[Feature.HEAD_MOVEMENT] = movement
        // Heuristic distress score from FACS-like cues (AU1 inner brow raise, AU4 brow lowerer,
        // AU15 lip corner depressor, AU20 lip stretch, AU7 lid tightener). Not a clinical measure.
        out[Feature.DISTRESS] = (0.30f * g("browInnerUp") +
                0.25f * out[Feature.BROW_FURROW]!! +
                0.20f * out[Feature.FROWN]!! +
                0.15f * avg("mouthStretchLeft", "mouthStretchRight") +
                0.10f * avg("eyeSquintLeft", "eyeSquintRight")) * 1.6f
        out[Feature.NO_FACE] = 0f

        // 5) Temporal smoothing (EMA) to suppress jitter
        for ((k, v) in out) {
            if (k == Feature.NO_FACE || k == Feature.HEAD_MOVEMENT) continue
            val prev = smoothed[k]
            val s = if (prev == null) v else prev + alpha * (v - prev)
            smoothed[k] = s
            out[k] = s
        }
        return out
    }

    /** Yaw, pitch, roll in degrees from MediaPipe's column-major 4x4 transform. */
    private fun headPose(m: FloatArray): FloatArray {
        val r00 = m[0]; val r10 = m[1]; val r20 = m[2]
        val r21 = m[6]; val r22 = m[10]
        val pitch = Math.toDegrees(atan2(r21, r22).toDouble()).toFloat()
        val yaw = Math.toDegrees(atan2(-r20, sqrt(r21 * r21 + r22 * r22)).toDouble()).toFloat()
        val roll = Math.toDegrees(atan2(r10, r00).toDouble()).toFloat()
        return floatArrayOf(yaw, pitch, roll)
    }

    private fun Float.sq() = this * this
}
