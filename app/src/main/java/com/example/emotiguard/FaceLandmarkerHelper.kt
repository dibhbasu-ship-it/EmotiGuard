package com.example.emotiguard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult

/** Wraps MediaPipe Face Landmarker in live-stream mode (468 landmarks + 52 blendshapes + head pose). */
class FaceLandmarkerHelper(context: Context, private val listener: Listener) {

    interface Listener {
        fun onFaceResult(result: FaceLandmarkerResult, imageWidth: Int, imageHeight: Int)
        fun onFaceError(message: String)
    }

    private var landmarker: FaceLandmarker? = null
    private var lastTs = 0L

    init {
        landmarker = try { create(context, Delegate.GPU) } catch (e: Exception) {
            Log.w(TAG, "GPU delegate unavailable, falling back to CPU: ${e.message}")
            try { create(context, Delegate.CPU) } catch (e2: Exception) {
                listener.onFaceError("Could not load face model: ${e2.message}"); null
            }
        }
    }

    private fun create(context: Context, delegate: Delegate): FaceLandmarker {
        val base = BaseOptions.builder()
            .setModelAssetPath("face_landmarker.task")
            .setDelegate(delegate)
            .build()
        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(base)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumFaces(1)
            .setMinFaceDetectionConfidence(0.5f)
            .setMinFacePresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .setOutputFaceBlendshapes(true)
            .setOutputFacialTransformationMatrixes(true)
            .setResultListener { result, input -> listener.onFaceResult(result, input.width, input.height) }
            .setErrorListener { e -> listener.onFaceError(e.message ?: "MediaPipe error") }
            .build()
        return FaceLandmarker.createFromOptions(context, options)
    }

    /** Called on the CameraX analysis thread. Always closes the ImageProxy. */
    fun detect(image: ImageProxy, mirror: Boolean) {
        val lm = landmarker
        if (lm == null) { image.close(); return }
        val frame: Bitmap
        try {
            val src = image.toBitmap()
            val m = Matrix().apply {
                postRotate(image.imageInfo.rotationDegrees.toFloat())
                if (mirror) postScale(-1f, 1f)
            }
            frame = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        } finally {
            image.close()
        }
        var ts = SystemClock.uptimeMillis()
        if (ts <= lastTs) ts = lastTs + 1   // MediaPipe requires strictly increasing timestamps
        lastTs = ts
        lm.detectAsync(BitmapImageBuilder(frame).build(), ts)
    }

    fun close() { landmarker?.close(); landmarker = null }

    companion object { private const val TAG = "FaceLandmarkerHelper" }
}
