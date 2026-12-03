package com.example.emotiguard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlin.math.max
import kotlin.math.min

/** Draws face landmarks over the camera preview plus a live panel of feature bars. */
class OverlayView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private var landmarks: List<NormalizedLandmark> = emptyList()
    private var imgW = 1
    private var imgH = 1
    private var features: Map<Feature, Float> = emptyMap()
    private var thresholds: Map<Feature, Float> = emptyMap()
    private var status = ""

    /** Face mesh (landmark dots) hidden by default; toggle with toggleMesh(). */
    var showMesh = false
        private set

    fun toggleMesh() { showMesh = !showMesh; invalidate() }

    private val dp = resources.displayMetrics.density
    private val pointPaint = Paint().apply { color = Color.CYAN; style = Paint.Style.FILL; isAntiAlias = true }
    private val panelPaint = Paint().apply { color = Color.argb(150, 0, 0, 0) }
    private val textPaint = Paint().apply { color = Color.WHITE; textSize = 11 * dp; isAntiAlias = true }
    private val statusPaint = Paint().apply { color = Color.YELLOW; textSize = 14 * dp; isAntiAlias = true; isFakeBoldText = true }
    private val barBg = Paint().apply { color = Color.argb(90, 255, 255, 255) }
    private val barFg = Paint().apply { color = Color.rgb(76, 175, 80) }
    private val barHot = Paint().apply { color = Color.rgb(244, 67, 54) }
    private val thrPaint = Paint().apply { color = Color.YELLOW; strokeWidth = 2 * dp }

    fun update(
        lms: List<NormalizedLandmark>, w: Int, h: Int,
        f: Map<Feature, Float>, thr: Map<Feature, Float>, statusText: String
    ) {
        landmarks = lms; imgW = w; imgH = h; features = f; thresholds = thr; status = statusText
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // Match PreviewView's FILL_CENTER scaling
        val scale = max(width / imgW.toFloat(), height / imgH.toFloat())
        val dx = (width - imgW * scale) / 2f
        val dy = (height - imgH * scale) / 2f
        if (showMesh) {
            for (p in landmarks) {
                canvas.drawCircle(p.x() * imgW * scale + dx, p.y() * imgH * scale + dy, 1.4f * dp, pointPaint)
            }
        }

        // Feature panel
        val rowH = 16 * dp
        val panelW = 230 * dp
        val top = 8 * dp
        val left = 8 * dp
        canvas.drawRect(left, top, left + panelW, top + rowH * (Feature.values().size + 1) + 6 * dp, panelPaint)
        canvas.drawText(status, left + 6 * dp, top + rowH - 3 * dp, statusPaint)
        val barLeft = left + 128 * dp
        val barW = panelW - 136 * dp
        Feature.values().forEachIndexed { i, feat ->
            val y = top + rowH * (i + 2)
            val v = features[feat] ?: 0f
            canvas.drawText(feat.label, left + 6 * dp, y - 4 * dp, textPaint)
            val frac = min(1f, max(0f, v / feat.displayMax))
            val thr = thresholds[feat]
            val hot = thr != null && v > thr
            canvas.drawRect(barLeft, y - 12 * dp, barLeft + barW, y - 4 * dp, barBg)
            canvas.drawRect(barLeft, y - 12 * dp, barLeft + barW * frac, y - 4 * dp, if (hot) barHot else barFg)
            if (thr != null) {
                val tx = barLeft + barW * min(1f, thr / feat.displayMax)
                canvas.drawLine(tx, y - 14 * dp, tx, y - 2 * dp, thrPaint)
            }
        }
    }
}
