package com.example.iris_chennai

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import java.util.Locale
import kotlin.math.max

class OverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var results: List<DetectionResult> = listOf()
    private var imageWidth: Int = 1
    private var imageHeight: Int = 1

    // Paint objects for drawing
    private val boxPaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 8f
        color = Color.MAGENTA
        isAntiAlias = true
    }

    private val linePaint = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = Color.CYAN
        isAntiAlias = true
    }

    private val textPaint = Paint().apply {
        textSize = 40f
        color = Color.BLACK
        style = Paint.Style.FILL
        typeface = Typeface.DEFAULT_BOLD
        isAntiAlias = true
    }

    private val textBackgroundPaint = Paint().apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private val labelPaint = Paint().apply {
        textSize = 35f
        color = Color.WHITE
        style = Paint.Style.FILL
        typeface = Typeface.DEFAULT_BOLD
        isAntiAlias = true
    }

    private val labelBackgroundPaint = Paint().apply {
        style = Paint.Style.FILL
        color = Color.MAGENTA
    }

    private val centerPointPaint = Paint().apply {
        color = Color.RED
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    fun setResults(
        detectionResults: List<DetectionResult>,
        imageHeight: Int,
        imageWidth: Int
    ) {
        this.results = detectionResults
        this.imageHeight = imageHeight
        this.imageWidth = imageWidth
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (results.isEmpty()) return

        // Calculate scale factors
        val scaleX = width.toFloat() / imageWidth
        val scaleY = height.toFloat() / imageHeight

        // Center point at bottom of frame
        val centerPointX = width / 2f
        val centerPointY = height.toFloat()

        // Draw center point marker
        canvas.drawCircle(centerPointX, centerPointY, 10f, centerPointPaint)

        for (result in results) {
            val detection = result.detection
            val box = detection.boundingBox

            // Scale bounding box to overlay coordinates
            val scaledBox = RectF(
                box.left * scaleX,
                box.top * scaleY,
                box.right * scaleX,
                box.bottom * scaleY
            )

            // Calculate object center
            val objectCenterX = (scaledBox.left + scaledBox.right) / 2
            val objectCenterY = (scaledBox.top + scaledBox.bottom) / 2

            // Draw line from object to center point
            canvas.drawLine(
                objectCenterX,
                objectCenterY,
                centerPointX,
                centerPointY,
                linePaint
            )

            // Draw bounding box
            canvas.drawRect(scaledBox, boxPaint)

            // Draw label with confidence
            val labelText = "${detection.label} ${String.format(Locale.US, "%.2f", detection.confidence)}"
            val labelBounds = Rect()
            labelPaint.getTextBounds(labelText, 0, labelText.length, labelBounds)

            val labelX = scaledBox.left
            val labelY = max(scaledBox.top - 10f, labelBounds.height().toFloat())

            // Draw label background
            canvas.drawRect(
                labelX,
                labelY - labelBounds.height(),
                labelX + labelBounds.width() + 20f,
                labelY + 10f,
                labelBackgroundPaint
            )

            // Draw label text
            canvas.drawText(
                labelText,
                labelX + 10f,
                labelY,
                labelPaint
            )

            // Draw distance text
            val distanceText = String.format(Locale.US, "%.2f m", result.distance)
            val distanceBounds = Rect()
            textPaint.getTextBounds(distanceText, 0, distanceText.length, distanceBounds)

            // Position text near object center
            val textX = objectCenterX - distanceBounds.width() / 2
            val textY = objectCenterY - distanceBounds.height() - 20f

            // Draw distance background (white box)
            canvas.drawRect(
                textX - 10f,
                textY - distanceBounds.height() - 10f,
                textX + distanceBounds.width() + 10f,
                textY + 10f,
                textBackgroundPaint
            )

            // Draw distance text (black text)
            canvas.drawText(
                distanceText,
                textX,
                textY,
                textPaint
            )
        }
    }

    fun clear() {
        results = listOf()
        invalidate()
    }
}