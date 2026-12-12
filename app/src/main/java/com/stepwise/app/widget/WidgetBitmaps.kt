package com.stepwise.app.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import kotlin.math.cos
import android.os.Build
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Glance has no arc or custom drawing, so the ring and the water glass are drawn into
 * small bitmaps and shown with Image. Colours follow Material You on Android 12+.
 */
object WidgetBitmaps {

    private fun isNight(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    fun accentColor(context: Context): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getColor(if (isNight(context)) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
        } else {
            if (isNight(context)) 0xFF8AD5B1.toInt() else 0xFF1B6E4F.toInt()
        }

    private fun trackColor(context: Context): Int =
        if (isNight(context)) 0x33FFFFFF else 0x1F000000

    private fun outlineColor(context: Context): Int =
        if (isNight(context)) 0x99FFFFFF.toInt() else 0x8A000000.toInt()

    private const val WATER_COLOR = 0xD93D8BFD.toInt()

    // iPhone-style ring colours (start, end) — same as the app.
    val STEPS = 0xFFE8104C.toInt() to 0xFFFF5C9A.toInt()
    val ACTIVE = 0xFF6FD600.toInt() to 0xFFC6FF3C.toInt()
    val WATER = 0xFF00A8E8.toInt() to 0xFF5CF0FF.toInt()

    private fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha shl 24)

    /**
     * Concentric gradient rings, outermost first, like the iPhone activity rings.
     * Each entry is (progress, start colour, end colour); progress over 1 laps again.
     */
    fun activityRings(rings: List<Triple<Float, Int, Int>>, sizePx: Int = 360, ringFraction: Float = 0.12f): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val stroke = sizePx * ringFraction
        val gap = sizePx * 0.012f
        val c = sizePx / 2f
        rings.forEachIndexed { i, (progress, start, end) ->
            val radius = c - stroke / 2f - i * (stroke + gap)
            if (radius <= 0f) return@forEachIndexed
            val rect = RectF(c - radius, c - radius, c + radius, c + radius)
            val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                color = withAlpha(start, 0x40)
            }
            canvas.drawArc(rect, 0f, 360f, false, track)
            val p = progress.coerceIn(0f, 3f)
            if (p <= 0.001f) return@forEachIndexed

            val firstLap = p.coerceAtMost(1f)
            val shader = if (firstLap < 1f) {
                SweepGradient(c, c, intArrayOf(start, end, end), floatArrayOf(0f, firstLap, 1f))
            } else {
                SweepGradient(c, c, start, end)
            }
            shader.setLocalMatrix(Matrix().apply { setRotate(-90f, c, c) })
            val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                this.shader = shader
            }
            canvas.drawArc(rect, -90f, 360f * firstLap, false, arc)

            val cap = Paint(Paint.ANTI_ALIAS_FLAG)
            fun point(angleFromTop: Float): Pair<Float, Float> {
                val rad = Math.toRadians((angleFromTop - 90f).toDouble())
                return (c + radius * cos(rad).toFloat()) to (c + radius * sin(rad).toFloat())
            }
            cap.color = start
            point(0f).let { (x, y) -> canvas.drawCircle(x, y, stroke / 2f, cap) }
            if (p > 1f) {
                val extra = 360f * (p - 1f)
                val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = stroke
                    color = end
                }
                canvas.drawArc(rect, -90f, extra, false, solid)
                cap.color = 0x59000000
                point(extra + 4f).let { (x, y) -> canvas.drawCircle(x, y, stroke * 0.58f, cap) }
                cap.color = end
                point(extra).let { (x, y) -> canvas.drawCircle(x, y, stroke / 2f, cap) }
            } else {
                cap.color = end
                point(360f * firstLap).let { (x, y) -> canvas.drawCircle(x, y, stroke / 2f, cap) }
            }
        }
        return bitmap
    }

    /** Progress ring. A completed goal draws a full ring plus a small dot marking the extra lap. */
    fun ring(context: Context, progress: Float, sizePx: Int = 300): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val stroke = sizePx * 0.1f
        val rect = RectF(stroke / 2, stroke / 2, sizePx - stroke / 2, sizePx - stroke / 2)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        paint.color = trackColor(context)
        canvas.drawArc(rect, 0f, 360f, false, paint)
        val clamped = progress.coerceIn(0f, 1f)
        if (clamped > 0f) {
            paint.color = accentColor(context)
            canvas.drawArc(rect, -90f, 360f * clamped, false, paint)
        }
        return bitmap
    }

    /** Tapered glass filled to [progress] with a gentle wave line. */
    fun glass(context: Context, progress: Float, widthPx: Int = 200, heightPx: Int = 260): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val w = widthPx.toFloat()
        val h = heightPx.toFloat()
        val strokeWidth = w * 0.04f
        val inset = w * 0.14f
        val top = strokeWidth
        val bottom = h - strokeWidth

        val glassPath = Path().apply {
            moveTo(strokeWidth, top)
            lineTo(w - strokeWidth, top)
            lineTo(w - inset, bottom)
            lineTo(inset, bottom)
            close()
        }

        val level = progress.coerceIn(0f, 1f)
        if (level > 0f) {
            canvas.save()
            canvas.clipPath(glassPath)
            val waterTop = bottom - (bottom - top) * level
            val amplitude = if (level < 0.98f) h * 0.02f else 0f
            val water = Path().apply {
                moveTo(0f, h)
                lineTo(0f, waterTop)
                val steps = 24
                for (i in 0..steps) {
                    val x = w * i / steps
                    val y = waterTop + (sin(x / w * 3.0 * PI) * amplitude).toFloat()
                    lineTo(x, y)
                }
                lineTo(w, h)
                close()
            }
            canvas.drawPath(water, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = WATER_COLOR })
            canvas.restore()
        }

        canvas.drawPath(
            glassPath,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth
                strokeJoin = Paint.Join.ROUND
                color = outlineColor(context)
            },
        )
        drawFace(canvas, w / 2f, h * 0.62f, w * 0.3f, level)
        return bitmap
    }

    /** A little face on the glass: sad and sweaty when empty, smiling when full. */
    private fun drawFace(canvas: Canvas, cx: Float, cy: Float, size: Float, level: Float) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0D2240.toInt() }
        val eyeDx = size * 0.45f
        canvas.drawCircle(cx - eyeDx, cy - size * 0.25f, size * 0.13f, ink)
        canvas.drawCircle(cx + eyeDx, cy - size * 0.25f, size * 0.13f, ink)
        val mouth = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0D2240.toInt()
            style = Paint.Style.STROKE
            strokeWidth = size * 0.11f
            strokeCap = Paint.Cap.ROUND
        }
        val rect = RectF(cx - size * 0.4f, cy - size * 0.05f, cx + size * 0.4f, cy + size * 0.45f)
        when {
            level >= 0.5f -> canvas.drawArc(rect, 20f, 140f, false, mouth) // smile
            level >= 0.25f -> canvas.drawLine(cx - size * 0.3f, cy + size * 0.2f, cx + size * 0.3f, cy + size * 0.2f, mouth)
            else -> {
                canvas.drawArc(RectF(rect.left, rect.top + size * 0.25f, rect.right, rect.bottom + size * 0.25f), 200f, 140f, false, mouth)
                val sweat = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9FE3FF.toInt() }
                canvas.drawCircle(cx + size * 1.0f, cy - size * 0.55f, size * 0.14f, sweat)
            }
        }
    }

    /**
     * Progress bar: drunk so far (bright gradient), planned by now (soft blue behind it)
     * and a white tick where the plan says you should be.
     */
    fun waterBar(consumedMl: Int, plannedMl: Int, goalMl: Int, widthPx: Int = 600, heightPx: Int = 36): Bitmap {
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val w = widthPx.toFloat()
        val h = heightPx.toFloat()
        val radius = h / 2f
        val goal = goalMl.coerceAtLeast(1).toFloat()
        canvas.drawRoundRect(RectF(0f, 0f, w, h), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2C2C2E.toInt() })
        val plannedX = (plannedMl / goal).coerceIn(0f, 1f) * w
        if (plannedX > 0f) {
            canvas.drawRoundRect(
                RectF(0f, 0f, plannedX.coerceAtLeast(h), h), radius, radius,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x5900A8E8 },
            )
        }
        val consumedX = (consumedMl / goal).coerceIn(0f, 1f) * w
        if (consumedX > 0f) {
            canvas.drawRoundRect(
                RectF(0f, 0f, consumedX.coerceAtLeast(h), h), radius, radius,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = Gradients.linear(0f, consumedX, 0xFF00A8E8.toInt(), 0xFF5CF0FF.toInt())
                },
            )
        }
        if (plannedMl in 1 until goalMl) {
            val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFFFF.toInt()
                strokeWidth = h * 0.16f
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(plannedX, h * 0.12f, plannedX, h * 0.88f, tick)
        }
        return bitmap
    }

    private object Gradients {
        fun linear(x0: Float, x1: Float, start: Int, end: Int) =
            android.graphics.LinearGradient(x0, 0f, x1.coerceAtLeast(x0 + 1f), 0f, start, end, android.graphics.Shader.TileMode.CLAMP)
    }

    fun ratio(value: Int, goal: Int, cap: Boolean = true): Float {
        if (goal <= 0) return 0f
        val r = value.toFloat() / goal
        return if (cap) min(1f, r) else r
    }
}
