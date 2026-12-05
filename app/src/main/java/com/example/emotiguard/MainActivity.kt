package com.example.emotiguard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity(), FaceLandmarkerHelper.Listener {

    private lateinit var previewView: PreviewView
    private lateinit var overlay: OverlayView
    private lateinit var txtLog: TextView
    private lateinit var btnMonitor: Button

    private lateinit var settings: AppSettings
    private lateinit var dispatcher: AlertDispatcher
    private lateinit var analysisExecutor: ExecutorService
    private var helper: FaceLandmarkerHelper? = null

    private val extractor = FeatureExtractor()
    private val engine = RuleEngine()
    @Volatile private var rules: List<Rule> = emptyList()
    @Volatile private var monitoring = true
    private val logLines = ArrayDeque<String>()

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted[Manifest.permission.CAMERA] == true || hasPerm(Manifest.permission.CAMERA)) startCamera()
        else Toast.makeText(this, "Camera permission is required", Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        supportActionBar?.hide()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        previewView = findViewById(R.id.previewView)
        overlay = findViewById(R.id.overlay)
        txtLog = findViewById(R.id.txtLog)
        btnMonitor = findViewById(R.id.btnMonitor)

        settings = AppSettings(this)
        dispatcher = AlertDispatcher(this, settings) { msg -> runOnUiThread { log(msg) } }
        analysisExecutor = Executors.newSingleThreadExecutor()
        analysisExecutor.execute { helper = FaceLandmarkerHelper(this, this) }

        findViewById<Button>(R.id.btnCalibrate).setOnClickListener {
            extractor.startCalibration(SystemClock.elapsedRealtime())
            engine.reset()
            log("Calibrating: keep a relaxed, neutral face…")
        }
        btnMonitor.setOnClickListener {
            monitoring = !monitoring
            engine.reset()
            btnMonitor.text = if (monitoring) "Pause" else "Resume"
            log(if (monitoring) "Monitoring resumed" else "Monitoring paused")
        }
        findViewById<Button>(R.id.btnStopAlarm).setOnClickListener { dispatcher.stopAlarm() }
        findViewById<Button>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        maybeStartWithConsent()
        log("Tip: tap Calibrate while looking neutral for best accuracy")
    }

    /** One-time consent + disclaimer shown before the camera starts. */
    private fun maybeStartWithConsent() {
        if (settings.consentGiven) { ensureCameraThenStart(); return }
        AlertDialog.Builder(this)
            .setTitle("Welcome to Facedynamics")
            .setMessage(
                "Facedynamics uses your front camera to detect facial movements " +
                "(mouth, eyes, eyebrows, head position) entirely on your device. " +
                "No video or face data is stored or sent anywhere.\n\n" +
                "This app is for entertainment and personal use only. It is NOT a safety, " +
                "medical, or driver-monitoring device — do not rely on it to keep anyone safe or awake.\n\n" +
                "By continuing you confirm you are the person being filmed (or have their permission) " +
                "and agree to the Privacy Policy."
            )
            .setCancelable(false)
            .setPositiveButton("Agree & continue") { _, _ ->
                settings.consentGiven = true
                ensureCameraThenStart()
            }
            .setNeutralButton("Privacy policy") { _, _ ->
                openUrl(PRIVACY_URL)
                maybeStartWithConsent()   // re-show so the user still has to accept
            }
            .setNegativeButton("Exit") { _, _ -> finish() }
            .show()
    }

    private fun ensureCameraThenStart() {
        if (hasPerm(Manifest.permission.CAMERA)) startCamera()
        else permLauncher.launch(arrayOf(Manifest.permission.CAMERA))
    }

    private fun openUrl(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        catch (e: Exception) { log("Couldn't open link: ${e.message}") }
    }

    override fun onResume() {
        super.onResume()
        rules = Entitlements.enforce(settings.rules, Entitlements.hasPro(settings))
        engine.reset()
    }

    private fun hasPerm(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val selector = ResolutionSelector.Builder()
                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                .build()
            val preview = Preview.Builder().setResolutionSelector(selector).build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(selector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            analysis.setAnalyzer(analysisExecutor) { image ->
                val h = helper
                if (h == null) image.close() else h.detect(image, mirror = true)
            }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
            } catch (e: Exception) {
                log("Camera error: ${e.message}")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    // Runs on MediaPipe's callback thread
    override fun onFaceResult(result: FaceLandmarkerResult, imageWidth: Int, imageHeight: Int) {
        val now = SystemClock.elapsedRealtime()
        val blend = result.faceBlendshapes().orElse(null)?.firstOrNull()
            ?.associate { it.categoryName() to it.score() }
        val matrix = result.facialTransformationMatrixes().orElse(null)?.firstOrNull()

        val features = extractor.update(blend, matrix, now)
        val currentRules = rules
        val fired = if (monitoring && !extractor.isCalibrating) engine.evaluate(currentRules, features, now)
                    else emptyList()

        val status = when {
            extractor.isCalibrating -> "CALIBRATING…"
            !monitoring -> "PAUSED"
            blend == null -> "NO FACE"
            !extractor.isCalibrated -> "MONITORING (uncalibrated)"
            else -> "MONITORING"
        }
        val thr = currentRules.filter { it.enabled && it.op == Op.GT }
            .groupBy { it.feature }.mapValues { e -> e.value.minOf { it.threshold } }

        runOnUiThread {
            overlay.update(imageWidth, imageHeight, features, thr, status)
            for ((rule, value) in fired) {
                log("RULE: ${rule.name} → ${rule.actions.joinToString()}")
                dispatcher.dispatch(rule, value)
            }
        }
    }

    override fun onFaceError(message: String) {
        runOnUiThread { log("ML error: $message") }
    }

    private fun log(msg: String) {
        val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        logLines.addFirst("$t  $msg")
        while (logLines.size > 6) logLines.removeLast()
        txtLog.text = logLines.joinToString("\n")
    }

    override fun onDestroy() {
        super.onDestroy()
        dispatcher.shutdown()
        analysisExecutor.execute { helper?.close(); helper = null }
        analysisExecutor.shutdown()
    }

    companion object {
        const val PRIVACY_URL = "https://dibhbasu-ship-it.github.io/EmotiGuard/"
    }
}
