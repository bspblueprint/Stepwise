package com.stepwise.app.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.widget.RemoteViews
import com.stepwise.app.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Frame-by-frame Droppy scenes for home-screen widgets. Widgets can't run Compose
 * animations, so each scene is drawn as 6 wide frames (9:5) on a transparent background and
 * played by a ViewFlipper. The ImageViews use fitCenter, so a scene fits any widget size
 * without cropping, and the transparent edges blend into the widget's dark card.
 */
object DroppyFrames {

    enum class Kind { ASK, SKIPPED, CELEBRATE }

    enum class Scene(val kind: Kind, val title: String, val line: String) {
        KNOCK(Kind.ASK, "Knock knock!", "Droppy is stuck in an empty glass"),
        SIGN(Kind.ASK, "Droppy has a request", "It's written on the sign"),
        CLOCK(Kind.ASK, "Water o'clock!", "The alarm won't stop until you drink"),
        POUR(Kind.ASK, "Pour one out… for you", "A fresh glass is ready"),
        FAINT(Kind.SKIPPED, "Droppy is fainting!", "You skipped. One glass revives me!"),
        RAISIN(Kind.SKIPPED, "I'm a raisin now…", "Two skips. Wrinkly and sad!"),
        DESERT(Kind.SKIPPED, "Desert mode!", "Tumbleweeds everywhere. Drink up!"),
        PARTY(Kind.CELEBRATE, "Glug glug! Thank you!", "Droppy is dancing"),
        SURF(Kind.CELEBRATE, "Riding the wave!", "Hydration level: legendary"),
        SWIM(Kind.CELEBRATE, "Splash! You did it!", "Droppy is swimming happily"),
    }

    val ASK_SCENES = listOf(Scene.KNOCK, Scene.SIGN, Scene.CLOCK, Scene.POUR)
    val CELEBRATE_SCENES = listOf(Scene.PARTY, Scene.SURF, Scene.SWIM)

    const val FRAMES = 6
    private const val W = 360
    private const val H = 200
    private val frameIds = intArrayOf(
        R.id.droppy_frame_0, R.id.droppy_frame_1, R.id.droppy_frame_2,
        R.id.droppy_frame_3, R.id.droppy_frame_4, R.id.droppy_frame_5,
    )

    /** RemoteViews with a ViewFlipper cycling through the scene's frames. */
    fun flipper(context: Context, scene: Scene): RemoteViews =
        flipper(context, List(FRAMES) { render(scene, it) })

    /** RemoteViews with a ViewFlipper playing [frames] (exactly [FRAMES] bitmaps). */
    fun flipper(context: Context, frames: List<Bitmap>): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_droppy_flipper)
        frameIds.forEachIndexed { i, id -> views.setImageViewBitmap(id, frames[i % frames.size]) }
        return views
    }

    /**
     * The glass shakes (big wobble settling to still), water sloshes and rises from
     * [fromLevel] to [toLevel] (0..1), a splash jumps out and "+250 ml" floats up.
     * Played once right after a +250 / +500 tap.
     */
    fun glassShake(fromLevel: Float, toLevel: Float, addedMl: Int): List<Bitmap> {
        val angles = floatArrayOf(-12f, 10f, -7f, 5f, -2f, 0f)
        return List(FRAMES) { i ->
            val w = 200f
            val h = 240f
            val bitmap = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
            val c = Canvas(bitmap)
            val t = i / (FRAMES - 1f)
            val eased = 1f - (1f - t) * (1f - t) * (1f - t)
            val level = (fromLevel + (toLevel - fromLevel) * eased).coerceIn(0f, 1f)
            val angle = angles[i]
            val left = 40f
            val right = 160f
            val top = 62f
            val bottom = 228f
            val glass = glassPath(left, right, top, bottom)

            c.save()
            c.rotate(angle, w / 2f, bottom)
            if (level > 0f) {
                c.save()
                c.clipPath(glass)
                val surface = bottom - (bottom - top) * level
                // The water leans the other way from the glass: a slosh.
                val tilt = -angle * 1.6f
                val water = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, surface - tilt)
                    quadTo(w / 2f, surface + 6f * sin(i * 1.7f), w, surface + tilt)
                    lineTo(w, h)
                    close()
                }
                c.drawPath(water, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, surface, 0f, bottom, 0xFF5CF0FF.toInt(), 0xFF1E88E5.toInt(), Shader.TileMode.CLAMP)
                })
                c.restore()
            }
            c.drawPath(glass, stroke(GLASS, 5f))
            // Happy little face on the glass
            val fy = bottom - 60f
            c.drawCircle(w / 2f - 16f, fy, 5f, fill(INK))
            c.drawCircle(w / 2f + 16f, fy, 5f, fill(INK))
            c.drawArc(RectF(w / 2f - 14f, fy + 2f, w / 2f + 14f, fy + 20f), 20f, 140f, false, stroke(INK, 4f))
            c.restore()

            // Splash out of the top on the first frames
            if (i in 0..3) {
                val rise = 14f + i * 10f
                val drop = fill(0xFF5CF0FF.toInt())
                c.drawCircle(w / 2f - 22f - i * 4f, top - rise + i * 3f, 5f, drop)
                c.drawCircle(w / 2f + 4f, top - rise - 6f, 6f, drop)
                c.drawCircle(w / 2f + 26f + i * 4f, top - rise + i * 3f, 4f, drop)
            }
            // "+250 ml" floats up and fades
            val alpha = (255 * (1f - t * 0.8f)).toInt().coerceIn(0, 255)
            c.drawText("+$addedMl ml", w / 2f, 40f - t * 22f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (alpha shl 24) or 0x005CF0FF
                textSize = 30f
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            })
            bitmap
        }
    }

    fun render(scene: Scene, frame: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        val f = Math.floorMod(frame, FRAMES)
        when (scene) {
            Scene.KNOCK -> knock(c, f)
            Scene.SIGN -> sign(c, f)
            Scene.CLOCK -> clock(c, f)
            Scene.POUR -> pour(c, f)
            Scene.FAINT -> faint(c, f)
            Scene.RAISIN -> raisin(c, f)
            Scene.DESERT -> desert(c, f)
            Scene.PARTY -> party(c, f)
            Scene.SURF -> surf(c, f)
            Scene.SWIM -> swim(c, f)
        }
        return bitmap
    }

    /** Square Droppy for the notification's large icon. */
    fun notificationPortrait(worried: Boolean): Bitmap {
        val size = 192
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.drawCircle(size / 2f, size / 2f, size / 2f, fill(0xFF0B1B2E.toInt()))
        val r = size * 0.22f
        val cx = size / 2f
        val cy = size * 0.64f
        body(c, cx, cy, r, PALE_TOP, PALE_BOTTOM)
        if (worried) spiralEyes(c, cx, cy, r, 30f) else droopyEyes(c, cx, cy, r, 0f)
        pantingMouth(c, cx, cy, r, 0f)
        sweat(c, cx + r * 0.95f, cy - r * 0.5f, r * 0.15f)
        return bitmap
    }

    // ---- Colours ------------------------------------------------------------------

    private val INK = 0xFF0D2240.toInt()
    private val BLUE_TOP = 0xFF8FDBFF.toInt()
    private val BLUE_BOTTOM = 0xFF1E88E5.toInt()
    private val PALE_TOP = 0xFFB8DDF5.toInt()
    private val PALE_BOTTOM = 0xFF6FA6D6.toInt()
    private val WATER = 0xCC3D8BFD.toInt()
    private val GLASS = 0xCCDDE7F0.toInt()
    private val YELLOW = 0xFFFFC107.toInt()
    private val PINK = 0xFFFF5C9A.toInt()
    private val LIME = 0xFFC6FF3C.toInt()
    private val CYAN = 0xFF5CF0FF.toInt()

    private fun phase(f: Int): Double = 2 * PI * f / FRAMES
    private fun osc(f: Int): Float = sin(phase(f)).toFloat()

    // ---- Ask scenes ---------------------------------------------------------------

    /** Droppy trapped in an empty glass, knocking on the wall from inside. */
    private fun knock(c: Canvas, f: Int) {
        val gl = 150f
        val gr = 270f
        val top = 30f
        val bottom = 188f
        val glass = glassPath(gl, gr, top, bottom)
        c.drawPath(glass, stroke(GLASS, 4f))
        val r = 30f
        val cx = 200f
        val cy = 150f
        body(c, cx, cy, r, PALE_TOP, PALE_BOTTOM)
        droopyEyes(c, cx, cy, r, look = 1f)
        c.drawOval(RectF(cx - 7f, cy + 8f, cx + 7f, cy + 18f), fill(INK))
        val hit = f % 2 == 1
        // Arm reaching to the right wall; fist touches it on knock frames
        val fistX = if (hit) 248f else 236f
        val fistY = 112f
        c.drawLine(cx + r * 0.8f, cy - 10f, fistX, fistY, stroke(0xFF6FA6D6.toInt(), 6f))
        c.drawCircle(fistX, fistY, 7f, fill(0xFF6FA6D6.toInt()))
        if (hit) {
            val bang = stroke(YELLOW, 4f)
            c.drawLine(280f, 96f, 298f, 86f, bang)
            c.drawLine(282f, 112f, 304f, 112f, bang)
            c.drawLine(280f, 128f, 298f, 138f, bang)
            text(c, "knock!", 318f, 70f, 22f, YELLOW)
        }
        bubble(c, 96f, 70f, 26f, if (f < 3) "?" else "!")
    }

    /** Droppy bouncing with a "DRINK ME!" sign that wobbles. */
    private fun sign(c: Canvas, f: Int) {
        val bob = -8f * (0.5f + 0.5f * osc(f))
        val r = 34f
        val cx = 120f
        val cy = 150f + bob
        // Stick and sign
        c.save()
        c.rotate(8f * osc(f + 1), 215f, 180f + bob)
        c.drawLine(215f, 185f + bob, 215f, 70f + bob, stroke(0xFFB07A4A.toInt(), 6f))
        val board = RectF(160f, 22f + bob, 330f, 88f + bob)
        c.drawRoundRect(board, 12f, 12f, fill(0xFFFFFFFF.toInt()))
        c.drawRoundRect(board, 12f, 12f, stroke(0xFF00A8E8.toInt(), 4f))
        text(c, "DRINK ME!", board.centerX(), board.centerY() + 12f, 32f, 0xFF00A8E8.toInt(), bold = true)
        c.restore()
        // Arm holding the stick
        c.drawLine(cx + r * 0.8f, cy - 8f, 212f, 130f + bob, stroke(0xFF1E88E5.toInt(), 6f))
        body(c, cx, cy, r, BLUE_TOP, BLUE_BOTTOM)
        normalEyes(c, cx, cy, r, look = 1f, blink = f == 4)
        smile(c, cx, cy, r)
        cheeks(c, cx, cy, r)
    }

    /** A ringing alarm clock shaking on the floor; Droppy points at it, shouting. */
    private fun clock(c: Canvas, f: Int) {
        val shake = if (f % 2 == 0) -10f else 10f
        val ccx = 255f
        val ccy = 120f
        c.save()
        c.rotate(shake, ccx, ccy + 50f)
        c.drawCircle(ccx - 34f, ccy - 46f, 16f, fill(0xFFFF7043.toInt()))
        c.drawCircle(ccx + 34f, ccy - 46f, 16f, fill(0xFFFF7043.toInt()))
        c.drawLine(ccx - 30f, ccy + 44f, ccx - 40f, ccy + 62f, stroke(0xFFFF7043.toInt(), 6f))
        c.drawLine(ccx + 30f, ccy + 44f, ccx + 40f, ccy + 62f, stroke(0xFFFF7043.toInt(), 6f))
        c.drawCircle(ccx, ccy, 52f, fill(0xFFFF7043.toInt()))
        c.drawCircle(ccx, ccy, 42f, fill(0xFFFFFFFF.toInt()))
        c.drawLine(ccx, ccy, ccx, ccy - 30f, stroke(INK, 5f))
        c.drawLine(ccx, ccy, ccx + 22f, ccy + 6f, stroke(INK, 5f))
        c.drawCircle(ccx, ccy, 5f, fill(INK))
        // Little water drop on the dial
        c.drawPath(dropPath(ccx - 18f, ccy + 22f, 6f), fill(0xFF1E88E5.toInt()))
        c.restore()
        val ring = stroke(YELLOW, 4f)
        val spread = if (f % 2 == 0) 0f else 6f
        c.drawArc(RectF(ccx - 82f - spread, ccy - 82f - spread, ccx + 82f + spread, ccy + 82f + spread), 220f, 40f, false, ring)
        c.drawArc(RectF(ccx - 82f - spread, ccy - 82f - spread, ccx + 82f + spread, ccy + 82f + spread), 280f, 40f, false, ring)
        text(c, "RING!", ccx, 22f, 24f, YELLOW, bold = true)
        // Droppy pointing
        val r = 32f
        val cx = 92f
        val cy = 150f
        c.drawLine(cx + r * 0.8f, cy - 14f, cx + r * 2.2f, cy - 40f + 6f * osc(f), stroke(0xFF1E88E5.toInt(), 6f))
        body(c, cx, cy, r, BLUE_TOP, BLUE_BOTTOM)
        normalEyes(c, cx, cy, r, look = 1f, blink = false)
        c.drawOval(RectF(cx - 10f, cy + 6f, cx + 10f, cy + 22f + 4f * (0.5f + 0.5f * osc(f))), fill(INK))
    }

    /** A bottle pours into a glass that fills up; Droppy cheers beside it. */
    private fun pour(c: Canvas, f: Int) {
        // Glass filling
        val gl = 170f
        val gr = 250f
        val top = 70f
        val bottom = 188f
        val glass = glassPath(gl, gr, top, bottom)
        val level = 0.15f + 0.6f * f / (FRAMES - 1)
        c.save()
        c.clipPath(glass)
        val waterTop = bottom - (bottom - top) * level
        c.drawRect(0f, waterTop, W.toFloat(), H.toFloat(), fill(WATER))
        c.restore()
        c.drawPath(glass, stroke(GLASS, 4f))
        // Bottle tilted over the glass
        c.save()
        c.rotate(-55f, 290f, 40f)
        c.drawRoundRect(RectF(270f, 20f, 310f, 110f), 10f, 10f, fill(0xCC90CAF9.toInt()))
        c.drawRect(RectF(280f, 4f, 300f, 22f), fill(0xFF1E88E5.toInt()))
        c.restore()
        // Stream
        c.drawLine(228f, 38f, 214f, waterTop, stroke(0xFF5CA9FF.toInt(), 6f))
        // Droppy cheering, arms up alternately
        val r = 30f
        val cx = 90f
        val cy = 150f - 6f * (0.5f + 0.5f * osc(f))
        val armUp = f % 2 == 0
        c.drawLine(cx - r * 0.8f, cy - 8f, cx - r * 1.5f, cy - if (armUp) 52f else 30f, stroke(0xFF1E88E5.toInt(), 6f))
        c.drawLine(cx + r * 0.8f, cy - 8f, cx + r * 1.5f, cy - if (armUp) 30f else 52f, stroke(0xFF1E88E5.toInt(), 6f))
        body(c, cx, cy, r, BLUE_TOP, BLUE_BOTTOM)
        normalEyes(c, cx, cy, r, look = 1f, blink = false)
        smile(c, cx, cy, r)
    }

    // ---- Skipped scenes -----------------------------------------------------------

    private fun faint(c: Canvas, f: Int) {
        val r = 36f
        val cx = 180f
        val cy = 142f
        c.drawOval(RectF(cx - 60f, 182f, cx + 60f, 196f), fill(0x55000000))
        c.save()
        c.rotate(14f * osc(f), cx, cy + r)
        body(c, cx, cy, r, PALE_TOP, PALE_BOTTOM)
        spiralEyes(c, cx, cy, r, f * 60f)
        wavyMouth(c, cx, cy + r * 0.38f, r * 0.5f, r * 0.07f)
        c.restore()
        repeat(4) { k ->
            val a = phase(f) + k * PI / 2
            val sx = cx + (64.0 * cos(a)).toFloat()
            val sy = 40f + (12.0 * sin(a)).toFloat()
            starShape(c, sx, sy, 6f, fill(if (k % 2 == 0) YELLOW else CYAN))
        }
        text(c, "@_@", 300f, 60f, 24f, 0xFFB8DDF5.toInt())
    }

    private fun raisin(c: Canvas, f: Int) {
        // Sun peeking and heat waves
        c.drawCircle(320f, 30f, 26f, fill(0xFFFFB300.toInt()))
        val heat = stroke(0x99FF7043.toInt(), 4f)
        repeat(3) { k ->
            val x = 140f + k * 40f
            val shift = 6f * osc(f + k)
            val p = Path().apply {
                moveTo(x, 50f + shift)
                quadTo(x + 8f, 40f + shift, x, 30f + shift)
                quadTo(x - 8f, 20f + shift, x, 10f + shift)
            }
            c.drawPath(p, heat)
        }
        val r = 34f
        val cx = 180f
        val cy = 148f
        val squash = 0.92f + 0.06f * osc(f)
        c.save()
        c.scale(1f, squash, cx, cy + r)
        body(c, cx, cy, r, 0xFF9C6B8E.toInt(), 0xFF5E2F55.toInt())
        val wrinkle = stroke(0x99331A2E.toInt(), 3f)
        c.drawArc(RectF(cx - 28f, cy - 42f, cx + 6f, cy - 22f), 200f, 120f, false, wrinkle)
        c.drawArc(RectF(cx - 2f, cy + 14f, cx + 28f, cy + 32f), 200f, 120f, false, wrinkle)
        c.drawArc(RectF(cx - 30f, cy + 6f, cx - 6f, cy + 24f), 200f, 120f, false, wrinkle)
        tiredEyes(c, cx, cy, r)
        frown(c, cx, cy, r)
        c.restore()
        // Tiny "help" flag
        c.drawLine(240f, 186f, 240f, 120f, stroke(0xFFB07A4A.toInt(), 3f))
        c.drawRect(RectF(240f, 120f, 286f, 142f), fill(0xFFFFFFFF.toInt()))
        text(c, "help", 263f, 137f, 16f, INK, bold = true)
    }

    private fun desert(c: Canvas, f: Int) {
        // Sun with turning rays
        val sx = 46f
        val sy = 42f
        val ray = stroke(0xFFFFB300.toInt(), 4f)
        repeat(8) { k ->
            val a = Math.toRadians(k * 45.0 + f * 8.0)
            c.drawLine(sx + (32 * cos(a)).toFloat(), sy + (32 * sin(a)).toFloat(), sx + (44 * cos(a)).toFloat(), sy + (44 * sin(a)).toFloat(), ray)
        }
        c.drawCircle(sx, sy, 24f, fill(0xFFFFB300.toInt()))
        // Dunes
        val dunes = Path().apply {
            moveTo(0f, 178f)
            quadTo(90f, 150f, 180f, 176f)
            quadTo(270f, 196f, W.toFloat(), 168f)
            lineTo(W.toFloat(), H.toFloat())
            lineTo(0f, H.toFloat())
            close()
        }
        c.drawPath(dunes, fill(0xFFE0B36A.toInt()))
        // Cactus
        val cactus = fill(0xFF43A047.toInt())
        c.drawRoundRect(RectF(300f, 100f, 316f, 172f), 8f, 8f, cactus)
        c.drawRoundRect(RectF(284f, 118f, 296f, 146f), 6f, 6f, cactus)
        c.drawRect(RectF(290f, 140f, 302f, 146f), cactus)
        // Tumbleweed rolling across
        val tx = 20f + f * 56f
        c.save()
        c.rotate(f * 60f, tx, 160f)
        val weed = stroke(0xFFA1887F.toInt(), 3f)
        c.drawCircle(tx, 160f, 14f, weed)
        c.drawLine(tx - 12f, 160f, tx + 12f, 160f, weed)
        c.drawLine(tx, 148f, tx, 172f, weed)
        c.restore()
        // Melting Droppy with puddle
        val r = 30f
        val cx = 200f
        val cy = 150f
        c.drawOval(RectF(cx - 52f, cy + 22f, cx + 52f, cy + 38f), fill(0xCC6FA6D6.toInt()))
        val melt = 0.72f + 0.08f * osc(f)
        c.save()
        c.scale(1f + (1f - melt) * 0.6f, melt, cx, cy + r)
        body(c, cx, cy, r, PALE_TOP, PALE_BOTTOM)
        spiralEyes(c, cx, cy, r, f * 60f)
        wavyMouth(c, cx, cy + r * 0.4f, r * 0.45f, r * 0.08f)
        c.restore()
        sweat(c, cx - 36f, cy - 40f + f * 4f, 5f)
        sweat(c, cx + 38f, cy - 30f + ((f + 3) % FRAMES) * 4f, 4f)
    }

    // ---- Celebrate scenes ---------------------------------------------------------

    private fun party(c: Canvas, f: Int) {
        val colors = intArrayOf(PINK, LIME, CYAN, YELLOW)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(18) { k ->
            paint.color = colors[k % colors.size]
            val x = ((k * 53 + f * 11) % W).toFloat()
            val y = ((k * 31 + f * 17) % 120).toFloat()
            c.save()
            c.rotate(k * 40f + f * 30f, x, y)
            c.drawRect(x - 6f, y - 2.5f, x + 6f, y + 2.5f, paint)
            c.restore()
        }
        val jump = -26f * (0.5f + 0.5f * osc(f))
        val r = 34f
        val cx = 180f
        val cy = 150f + jump
        val armUp = f % 2 == 0
        c.drawLine(cx - r * 0.8f, cy - 8f, cx - r * 1.6f, cy - if (armUp) 56f else 34f, stroke(0xFF1E88E5.toInt(), 6f))
        c.drawLine(cx + r * 0.8f, cy - 8f, cx + r * 1.6f, cy - if (armUp) 34f else 56f, stroke(0xFF1E88E5.toInt(), 6f))
        body(c, cx, cy, r, BLUE_TOP, BLUE_BOTTOM)
        happyEyes(c, cx, cy, r)
        bigSmile(c, cx, cy, r)
        cheeks(c, cx, cy, r)
        c.drawOval(RectF(cx - 40f, 186f, cx + 40f, 196f), fill(0x44000000))
    }

    private fun surf(c: Canvas, f: Int) {
        // Moving wave
        val wave = Path().apply {
            moveTo(0f, H.toFloat())
            lineTo(0f, 150f)
            var x = 0f
            while (x <= W) {
                lineTo(x, 150f + 14f * sin(x / 40f + phase(f)).toFloat())
                x += 8f
            }
            lineTo(W.toFloat(), H.toFloat())
            close()
        }
        c.drawPath(wave, fill(0xDD1E88E5.toInt()))
        val crestX = 180f
        val crestY = 150f + 14f * sin(crestX / 40f + phase(f)).toFloat()
        // Surfboard tilting with the wave
        c.save()
        c.rotate(-10f * cos(crestX / 40f + phase(f)).toFloat(), crestX, crestY - 6f)
        c.drawRoundRect(RectF(crestX - 60f, crestY - 14f, crestX + 60f, crestY - 2f), 8f, 8f, fill(YELLOW))
        c.restore()
        // Spray
        repeat(4) { k ->
            c.drawCircle(crestX + 70f + k * 10f, crestY - 20f - ((f + k) % 3) * 8f, 3f, fill(0xFFFFFFFF.toInt()))
        }
        val r = 30f
        val cx = crestX
        val cy = crestY - 14f - r
        c.drawLine(cx - r * 0.8f, cy - 8f, cx - r * 1.7f, cy - 22f, stroke(0xFF1E88E5.toInt(), 6f))
        c.drawLine(cx + r * 0.8f, cy - 8f, cx + r * 1.7f, cy - 22f, stroke(0xFF1E88E5.toInt(), 6f))
        body(c, cx, cy, r, BLUE_TOP, BLUE_BOTTOM)
        sunglasses(c, cx, cy, r)
        bigSmile(c, cx, cy, r)
        text(c, "cowabunga!", 300f, 40f, 20f, CYAN, bold = true)
    }

    private fun swim(c: Canvas, f: Int) {
        val gl = 110f
        val gr = 250f
        val top = 24f
        val bottom = 190f
        val glass = glassPath(gl, gr, top, bottom)
        val waterTop = 64f
        c.save()
        c.clipPath(glass)
        val surface = Path().apply {
            moveTo(0f, H.toFloat())
            lineTo(0f, waterTop)
            var x = 0f
            while (x <= W) {
                lineTo(x, waterTop + 4f * sin(x / 18f + phase(f)).toFloat())
                x += 6f
            }
            lineTo(W.toFloat(), H.toFloat())
            close()
        }
        c.drawPath(surface, fill(WATER))
        // Bubbles rising
        repeat(5) { k ->
            val bx = 130f + k * 26f
            val by = bottom - ((f * 18 + k * 30) % 110)
            c.drawCircle(bx, by, 4f + (k % 2) * 2f, stroke(0xCCFFFFFF.toInt(), 2f))
        }
        c.restore()
        c.drawPath(glass, stroke(GLASS, 4f))
        // Droppy floating at the surface, paddling
        val r = 26f
        val cx = 180f + 10f * osc(f)
        val cy = waterTop + 18f + 3f * osc(f + 1)
        val paddle = f % 2 == 0
        c.drawLine(cx - r * 0.8f, cy - 4f, cx - r * 1.5f, cy + if (paddle) -16f else 6f, stroke(0xFF8FDBFF.toInt(), 5f))
        c.drawLine(cx + r * 0.8f, cy - 4f, cx + r * 1.5f, cy + if (paddle) 6f else -16f, stroke(0xFF8FDBFF.toInt(), 5f))
        body(c, cx, cy, r, BLUE_TOP, BLUE_BOTTOM)
        happyEyes(c, cx, cy, r)
        smile(c, cx, cy, r)
        cheeks(c, cx, cy, r)
        text(c, "splash!", 310f, 60f, 22f, CYAN, bold = true)
    }

    // ---- Parts --------------------------------------------------------------------

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun stroke(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        c.drawText(s, x, y, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            textAlign = Paint.Align.CENTER
            isFakeBoldText = bold
        })
    }

    private fun glassPath(left: Float, right: Float, top: Float, bottom: Float): Path {
        val inset = (right - left) * 0.12f
        return Path().apply {
            moveTo(left, top)
            lineTo(right, top)
            lineTo(right - inset, bottom)
            lineTo(left + inset, bottom)
            close()
        }
    }

    private fun dropPath(cx: Float, cy: Float, r: Float): Path = Path().apply {
        val tip = cy - r * 2.05f
        moveTo(cx, tip)
        quadTo(cx + r * 0.95f, cy - r * 0.95f, cx + r, cy)
        arcTo(RectF(cx - r, cy - r, cx + r, cy + r), 0f, 180f, false)
        quadTo(cx - r * 0.95f, cy - r * 0.95f, cx, tip)
        close()
    }

    private fun body(c: Canvas, cx: Float, cy: Float, r: Float, top: Int, bottom: Int) {
        val path = dropPath(cx, cy, r)
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, cy - r * 2f, 0f, cy + r, top, bottom, Shader.TileMode.CLAMP)
        })
        c.drawPath(path, stroke(0x590D47A1, r * 0.05f))
        c.drawOval(RectF(cx - r * 0.62f, cy - r * 0.78f, cx - r * 0.34f, cy - r * 0.28f), fill(0x8CFFFFFF.toInt()))
    }

    private fun normalEyes(c: Canvas, cx: Float, cy: Float, r: Float, look: Float, blink: Boolean) {
        listOf(cx - r * 0.36f, cx + r * 0.36f).forEach { ex ->
            val ey = cy - r * 0.12f
            if (blink) {
                c.drawLine(ex - r * 0.18f, ey, ex + r * 0.18f, ey, stroke(INK, r * 0.07f))
            } else {
                c.drawCircle(ex, ey, r * 0.2f, fill(0xFFFFFFFF.toInt()))
                c.drawCircle(ex + look * r * 0.07f, ey + r * 0.02f, r * 0.1f, fill(INK))
                c.drawCircle(ex + look * r * 0.07f + r * 0.03f, ey - r * 0.03f, r * 0.03f, fill(0xFFFFFFFF.toInt()))
            }
        }
    }

    private fun droopyEyes(c: Canvas, cx: Float, cy: Float, r: Float, look: Float) {
        val eyeR = r * 0.2f
        listOf(cx - r * 0.36f, cx + r * 0.36f).forEach { ex ->
            val ey = cy - r * 0.12f
            c.drawCircle(ex, ey, eyeR, fill(0xFFFFFFFF.toInt()))
            c.drawCircle(ex + look * eyeR * 0.35f, ey + eyeR * 0.15f, eyeR * 0.48f, fill(INK))
            c.drawArc(RectF(ex - eyeR * 1.05f, ey - eyeR * 1.05f, ex + eyeR * 1.05f, ey + eyeR * 0.65f), 180f, 180f, true, fill(0xFF8DBCE3.toInt()))
        }
    }

    private fun tiredEyes(c: Canvas, cx: Float, cy: Float, r: Float) {
        listOf(cx - r * 0.36f, cx + r * 0.36f).forEach { ex ->
            val ey = cy - r * 0.1f
            c.drawArc(RectF(ex - r * 0.18f, ey - r * 0.12f, ex + r * 0.18f, ey + r * 0.14f), 20f, 140f, false, stroke(INK, r * 0.07f))
        }
    }

    private fun spiralEyes(c: Canvas, cx: Float, cy: Float, r: Float, rotation: Float) {
        val line = stroke(INK, r * 0.05f)
        listOf(cx - r * 0.36f, cx + r * 0.36f).forEach { ex ->
            val ey = cy - r * 0.12f
            val p = Path()
            val steps = 40
            for (i in 0..steps) {
                val t = i / steps.toDouble()
                val a = t * 2.2 * 2 * PI + Math.toRadians(rotation.toDouble())
                val rad = r * 0.2f * t
                val x = ex + (rad * cos(a)).toFloat()
                val y = ey + (rad * sin(a)).toFloat()
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            c.drawPath(p, line)
        }
    }

    private fun happyEyes(c: Canvas, cx: Float, cy: Float, r: Float) {
        listOf(cx - r * 0.36f, cx + r * 0.36f).forEach { ex ->
            val ey = cy - r * 0.1f
            c.drawArc(RectF(ex - r * 0.18f, ey - r * 0.1f, ex + r * 0.18f, ey + r * 0.2f), 200f, 140f, false, stroke(INK, r * 0.08f))
        }
    }

    private fun sunglasses(c: Canvas, cx: Float, cy: Float, r: Float) {
        val ey = cy - r * 0.14f
        val dark = fill(0xFF101418.toInt())
        c.drawRoundRect(RectF(cx - r * 0.62f, ey - r * 0.16f, cx - r * 0.08f, ey + r * 0.16f), r * 0.1f, r * 0.1f, dark)
        c.drawRoundRect(RectF(cx + r * 0.08f, ey - r * 0.16f, cx + r * 0.62f, ey + r * 0.16f), r * 0.1f, r * 0.1f, dark)
        c.drawLine(cx - r * 0.08f, ey - r * 0.05f, cx + r * 0.08f, ey - r * 0.05f, stroke(0xFF101418.toInt(), r * 0.06f))
        c.drawLine(cx - r * 0.5f, ey - r * 0.08f, cx - r * 0.3f, ey - r * 0.08f, stroke(0x99FFFFFF.toInt(), r * 0.04f))
    }

    private fun pantingMouth(c: Canvas, cx: Float, cy: Float, r: Float, wag: Float) {
        val my = cy + r * 0.35f
        c.drawOval(RectF(cx - r * 0.22f, my - r * 0.12f, cx + r * 0.22f, my + r * 0.2f), fill(INK))
        val tx = cx - r * 0.12f + wag * r * 0.06f
        c.drawRoundRect(RectF(tx, my + r * 0.05f, tx + r * 0.24f, my + r * 0.4f), r * 0.12f, r * 0.12f, fill(0xFFFF6F91.toInt()))
    }

    private fun smile(c: Canvas, cx: Float, cy: Float, r: Float) {
        c.drawArc(RectF(cx - r * 0.25f, cy + r * 0.12f, cx + r * 0.25f, cy + r * 0.45f), 20f, 140f, false, stroke(INK, r * 0.07f))
    }

    private fun frown(c: Canvas, cx: Float, cy: Float, r: Float) {
        c.drawArc(RectF(cx - r * 0.22f, cy + r * 0.35f, cx + r * 0.22f, cy + r * 0.65f), 200f, 140f, false, stroke(INK, r * 0.07f))
    }

    private fun bigSmile(c: Canvas, cx: Float, cy: Float, r: Float) {
        val my = cy + r * 0.3f
        c.drawArc(RectF(cx - r * 0.36f, my - r * 0.24f, cx + r * 0.36f, my + r * 0.36f), 0f, 180f, true, fill(INK))
        c.drawOval(RectF(cx - r * 0.16f, my + r * 0.12f, cx + r * 0.16f, my + r * 0.3f), fill(0xFFFF6F91.toInt()))
    }

    private fun wavyMouth(c: Canvas, cx: Float, y: Float, width: Float, amp: Float) {
        val p = Path()
        for (i in 0..4) {
            val x = cx - width / 2f + width * i / 4
            val yy = y + if (i % 2 == 0) -amp else amp
            if (i == 0) p.moveTo(x, yy) else p.lineTo(x, yy)
        }
        c.drawPath(p, stroke(INK, amp))
    }

    private fun cheeks(c: Canvas, cx: Float, cy: Float, r: Float) {
        c.drawCircle(cx - r * 0.58f, cy + r * 0.18f, r * 0.12f, fill(0x88FF8FB1.toInt()))
        c.drawCircle(cx + r * 0.58f, cy + r * 0.18f, r * 0.12f, fill(0x88FF8FB1.toInt()))
    }

    private fun sweat(c: Canvas, x: Float, y: Float, size: Float) {
        val p = Path().apply {
            moveTo(x, y - size * 1.4f)
            quadTo(x + size, y, x, y + size * 0.6f)
            quadTo(x - size, y, x, y - size * 1.4f)
            close()
        }
        c.drawPath(p, fill(0xFF9FE3FF.toInt()))
    }

    private fun bubble(c: Canvas, x: Float, y: Float, radius: Float, s: String) {
        c.drawCircle(x, y, radius, fill(0xFFFFFFFF.toInt()))
        val tail = Path().apply {
            moveTo(x + radius * 0.3f, y + radius * 0.8f)
            lineTo(x + radius * 1.1f, y + radius * 1.6f)
            lineTo(x + radius * 0.8f, y + radius * 0.4f)
            close()
        }
        c.drawPath(tail, fill(0xFFFFFFFF.toInt()))
        text(c, s, x, y + radius * 0.5f, radius * 1.4f, 0xFF0D47A1.toInt(), bold = true)
    }

    private fun starShape(c: Canvas, x: Float, y: Float, s: Float, paint: Paint) {
        val p = Path().apply {
            moveTo(x, y - s * 2f)
            lineTo(x + s * 0.5f, y - s * 0.5f)
            lineTo(x + s * 2f, y)
            lineTo(x + s * 0.5f, y + s * 0.5f)
            lineTo(x, y + s * 2f)
            lineTo(x - s * 0.5f, y + s * 0.5f)
            lineTo(x - s * 2f, y)
            lineTo(x - s * 0.5f, y - s * 0.5f)
            close()
        }
        c.drawPath(p, paint)
    }
}
