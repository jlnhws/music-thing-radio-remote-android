package app.radioremote

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

/**
 * Radio Remote panel (an 8mu held upright), drawn in panel units traced from
 * musicthing.co.uk/images/radio-music-docs/quickstart_rr.svg. Fader 0 is the top
 * one; value 0 is fully left.
 */
class RemotePanel(
    ctx: Context,
    private val onFader: (Int, Int) -> Unit,
    private val onButton: (Int, Boolean) -> Unit,
) : View(ctx) {

    private companion object {
        const val W = 722f
        const val H = 1245f
        const val TRACK_L = 80f
        const val TRACK_R = 654f
        const val TRACK_H = 34f
        const val CAP_W = 90f
        const val CAP_H = 44f
        val FADER_Y = floatArrayOf(74f, 211f, 349f, 487f, 625f, 764f, 902f, 1039f)
        val BUTTON_Y = floatArrayOf(145f, 418f, 700f, 967f)
        // button i owns this vertical band of the right column
        val BUTTON_BAND = arrayOf(0f to 279f, 279f to 557f, 557f to 835f, 835f to H)
        const val BUTTON_X = 689f

        val SEGMENTS = listOf(
            1 to listOf("OFF", "FINE", "± 1", "± 2"),
            4 to listOf("TAPE", "♫", "90s"),
            5 to listOf("OFF", "→", "⟷"),
            6 to listOf("SHARP", "SOFT", "RADIO"),
            7 to listOf("OFF", "1", "2", "4", "8", "16"),
        )
        val BOXED = mapOf(4 to "MODE", 5 to "LOOP", 6 to "TUNER", 7 to "PULSE")
        val BOX_W = mapOf(1 to 0f, 4 to 142f, 5 to 142f, 6 to 142f, 7 to 140f)

        const val PANEL = 0xFF383838.toInt()
        const val YELLOW = 0xFFF5E400.toInt()
        const val WHITE = 0xFFFFFFFF.toInt()
        const val BLACK = 0xFF000000.toInt()
        val CAP = intArrayOf(
            0xFFE8261C.toInt(), 0xFFE8261C.toInt(), // red
            0xFFF26B1D.toInt(), 0xFFF26B1D.toInt(), // orange
            0xFFF5C200.toInt(), 0xFFF5C200.toInt(), // yellow
            0xFFEDEDE6.toInt(), 0xFFEDEDE6.toInt(), // white
        )
    }

    /** Cap positions, 0 = fully left. */
    private val pos = IntArray(8)
    val values get() = pos.copyOf()

    var sizePct = 100
    var fillHeight = true
    var vAlign = 1
    var hAlign = 1
    private var vw = 0f
    private var vh = 0f
    private val pressed = BooleanArray(4)
    val haptics = Haptics(ctx)
    private val pointerFader = HashMap<Int, Int>()
    private val pointerButton = HashMap<Int, Int>()

    private var scale = 1f
    // rows get spread out vertically to fill tall screens; text and caps keep their shape
    private var stretch = 1f
    private var ox = 0f
    private var oy = 0f

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dotted = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = YELLOW; strokeWidth = 2.5f
        pathEffect = DashPathEffect(floatArrayOf(3f, 6f), 0f)
    }
    private val condensed = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = condensed }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        vw = w.toFloat(); vh = h.toFloat()
        relayout()
    }

    fun relayout() {
        if (vw == 0f) return
        if (fillHeight) {
            // edge to edge: full width, stretched down to the bottom
            scale = vw / W
            stretch = vh / (H * scale)
            ox = 0f; oy = 0f
        } else {
            val m = 6 * resources.displayMetrics.density
            val aw = vw - 2 * m; val ah = vh - 2 * m
            scale = aw * sizePct / 100f / W
            if (H * scale > ah) scale = ah / H
            stretch = 1f
            ox = m + (aw - W * scale) * hAlign / 2f
            oy = m + (ah - H * scale) * vAlign / 2f
        }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        c.save()
        c.translate(ox, oy)
        c.scale(scale, scale)

        fill.color = PANEL
        c.drawRoundRect(0f, 0f, W, H * stretch, 40f, 40f, fill)
        if (fillHeight) c.drawRect(0f, 40f, W, H * stretch, fill) // square off the bottom corners

        at(c, FADER_Y[0]) { drawSpeedTicks(c) }
        at(c, 160f) { label(c, "SPEED", TRACK_L, 160f, 40f, WHITE) }
        at(c, 279f) { divider(c, 279f) }

        at(c, 322f) { label(c, "START", TRACK_L, 322f, 40f, WHITE) }
        at(c, 418f) {
            stroke.color = YELLOW; stroke.strokeWidth = 2.5f
            for (i in 0 until 20) {
                val x = TRACK_L + 3 + i * (TRACK_R - TRACK_L - 6) / 19
                c.drawLine(x, 398f, x, 438f, stroke)
            }
        }
        at(c, 540f) { label(c, "END", TRACK_R, 540f, 40f, WHITE, Paint.Align.RIGHT) }
        at(c, 557f) { divider(c, 557f) }

        at(c, 600f) { label(c, "DEFAULT", TRACK_L, 600f, 22f, YELLOW) }
        for ((i, names) in SEGMENTS) {
            at(c, FADER_Y[i]) { segments(c, i, names, BOXED[i], BOX_W.getValue(i)) }
        }

        at(c, 1184f) {
            label(c, "RADIO", TRACK_L, 1168f, 34f, YELLOW)
            label(c, "REMOTE", TRACK_L, 1200f, 34f, YELLOW)
            text.textScaleX = 0.82f
            label(c, "Music Thing Modular", 697f, 1200f, 44f, YELLOW, Paint.Align.RIGHT)
            text.textScaleX = 1f
        }

        for (i in 0 until 8) at(c, FADER_Y[i]) { drawFader(c, i) }
        for (i in 0 until 4) at(c, BUTTON_Y[i]) { drawButton(c, i) }
        c.restore()
    }

    /** Draws [block] in original panel units, shifted so [anchor] lands on its stretched spot. */
    private inline fun at(c: Canvas, anchor: Float, block: () -> Unit) {
        c.save()
        c.translate(0f, anchor * (stretch - 1f))
        block()
        c.restore()
    }

    private fun drawFader(c: Canvas, i: Int) {
        val y = FADER_Y[i]
        fill.color = BLACK
        c.drawRect(TRACK_L, y - TRACK_H / 2, TRACK_R, y + TRACK_H / 2, fill)
        val cx = capX(pos[i])
        fill.color = CAP[i]
        c.drawRoundRect(cx - CAP_W / 2, y - CAP_H / 2, cx + CAP_W / 2, y + CAP_H / 2, CAP_H / 2, CAP_H / 2, fill)
    }

    private fun drawSpeedTicks(c: Canvas) {
        stroke.color = YELLOW; stroke.strokeWidth = 3f
        val y = FADER_Y[0]
        val n = 14
        for (k in -n..n) {
            val u = k.toFloat() / n
            val t = 0.5f + 0.5f * sign(u) * abs(u).pow(0.45f)
            val x = TRACK_L + 3 + t * (TRACK_R - TRACK_L - 6)
            c.drawLine(x, y - TRACK_H / 2 - 16, x, y - TRACK_H / 2 - 2, stroke)
            if (abs(k) % 2 == 0) c.drawLine(x, y + TRACK_H / 2 + 2, x, y + TRACK_H / 2 + 18, stroke)
        }
    }

    /** Labels under fader [i], split into equal zones after an optional white boxed name. */
    private fun segments(c: Canvas, i: Int, names: List<String>, boxed: String?, boxW: Float) {
        val y = FADER_Y[i]
        var left = TRACK_L
        if (boxed != null && boxW > 0f) {
            fill.color = WHITE
            c.drawRect(TRACK_L, y + 22, TRACK_L + boxW, y + 62, fill)
            text.textSize = 38f; text.color = PANEL; text.textAlign = Paint.Align.CENTER
            c.drawText(boxed, TRACK_L + boxW / 2, y + 56, text)
            left = TRACK_L + boxW
        }
        val zone = (TRACK_R - left) / names.size
        stroke.color = YELLOW; stroke.strokeWidth = 2.5f
        names.forEachIndexed { k, n ->
            label(c, n, left + zone * (k + 0.5f), y + 56, 34f, WHITE, Paint.Align.CENTER)
            if (k > 0) {
                val x = left + zone * k
                c.drawLine(x, y - TRACK_H / 2 - 14, x, y - TRACK_H / 2 - 2, stroke)
                c.drawLine(x, y + 24, x, y + 60, stroke)
            }
        }
    }

    private fun divider(c: Canvas, y: Float) = c.drawLine(0f, y, W, y, dotted)

    private fun label(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.LEFT) {
        text.textSize = size; text.color = color; text.textAlign = align
        c.drawText(s, x, y, text)
    }

    private fun drawButton(c: Canvas, i: Int) {
        val x = BUTTON_X
        val y = BUTTON_Y[i]
        val g = glow[i]
        if (g > 0f) {
            fill.color = YELLOW
            fill.alpha = (g * 255).toInt()
            c.drawCircle(x, y, 30f, fill)
            fill.alpha = 255
        }
        val ink = ArgbEvaluator().evaluate(g, YELLOW, PANEL) as Int
        fill.color = ink
        stroke.color = ink; stroke.strokeWidth = 5f
        when (i) {
            0 -> { // pause
                c.drawRect(x - 11, y - 14, x - 4, y + 14, fill)
                c.drawRect(x + 4, y - 14, x + 11, y + 14, fill)
            }
            1 -> { // reset / play
                val p = Path().apply { moveTo(x - 12, y - 15); lineTo(x + 15, y); lineTo(x - 12, y + 15); close() }
                c.drawPath(p, fill)
            }
            2 -> { // gyro: two hooks pointing opposite ways
                val p = Path().apply {
                    moveTo(x - 10, y + 14); lineTo(x - 10, y - 6)
                    arcTo(RectF(x - 10, y - 16, x + 0, y - 4), 180f, 180f)
                    lineTo(x, y + 4)
                    arcTo(RectF(x, y - 2, x + 10, y + 10), 180f, -180f)
                    lineTo(x + 10, y - 14)
                }
                c.drawPath(p, stroke)
                c.drawLine(x - 10, y + 14, x - 15, y + 8, stroke); c.drawLine(x - 10, y + 14, x - 5, y + 8, stroke)
                c.drawLine(x + 10, y - 14, x + 5, y - 8, stroke); c.drawLine(x + 10, y - 14, x + 15, y - 8, stroke)
            }
            3 -> { // pulse ÷ over ×
                label(c, "÷", x, y - 2, 30f, ink, Paint.Align.CENTER)
                label(c, "×", x, y + 24, 30f, ink, Paint.Align.CENTER)
            }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val idx = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                val id = e.getPointerId(idx)
                val px = (e.getX(idx) - ox) / scale
                val py = (e.getY(idx) - oy) / scale / stretch
                val b = buttonAt(px, py)
                if (b >= 0) {
                    pointerButton[id] = b
                    setButton(b, true)
                } else {
                    val f = faderAt(py)
                    if (f >= 0) { pointerFader[id] = f; drag(f, px) }
                }
            }
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) {
                val f = pointerFader[e.getPointerId(p)] ?: continue
                drag(f, (e.getX(p) - ox) / scale)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> release(e.getPointerId(idx))
            MotionEvent.ACTION_CANCEL -> {
                pointerFader.clear()
                pointerButton.keys.toList().forEach(::release)
            }
        }
        return true
    }

    private fun release(id: Int) {
        pointerFader.remove(id)
        pointerButton.remove(id)?.let { b -> if (b !in pointerButton.values) setButton(b, false) }
    }

    private fun buttonAt(px: Float, py: Float): Int {
        if (px < TRACK_R + 8) return -1
        return BUTTON_BAND.indexOfFirst { (a, b) -> py in a..b }
    }

    private fun faderAt(py: Float): Int {
        var best = -1
        var bestD = 70f
        FADER_Y.forEachIndexed { i, y -> val d = abs(py - y); if (d < bestD) { best = i; bestD = d } }
        return best
    }

    private fun drag(f: Int, px: Float) {
        val t = ((px - TRACK_L - CAP_W / 2) / (TRACK_R - TRACK_L - CAP_W)).coerceIn(0f, 1f)
        val v = (t * 127).toInt()
        if (v == pos[f]) return
        val old = pos[f]
        pos[f] = v
        invalidate()
        onFader(f, v)
        dragHaptic(f, old, v)
    }

    private fun capX(v: Int) = TRACK_L + CAP_W / 2 + v / 127f * (TRACK_R - TRACK_L - CAP_W)

    /** Which label zone the cap sits in, or -1 for continuous faders. */
    private fun zone(f: Int, v: Int): Int {
        val names = SEGMENTS.firstOrNull { it.first == f }?.second ?: return -1
        val left = TRACK_L + (BOX_W[f] ?: 0f)
        val w = (TRACK_R - left) / names.size
        return ((capX(v) - left) / w).toInt().coerceIn(0, names.size - 1)
    }

    private fun dragHaptic(f: Int, old: Int, v: Int) {
        val z = zone(f, v)
        val kind = when {
            z >= 0 -> if (z != zone(f, old)) Haptics.Kind.DETENT else return
            v == 0 || v == 127 -> Haptics.Kind.DETENT
            v / 16 != old / 16 -> Haptics.Kind.LIGHT
            else -> return
        }
        haptics.play(kind)
    }

    /** For hardware keys: same as touching button [b]. */
    fun press(b: Int, down: Boolean) = setButton(b, down)

    // quick taps (esp. volume keys) are over in a few ms, so the lit state fades out after release
    private val glow = FloatArray(4)
    private val fades = arrayOfNulls<ValueAnimator>(4)

    private fun setButton(b: Int, down: Boolean) {
        if (pressed[b] == down) return
        pressed[b] = down
        fades[b]?.cancel()
        if (down) glow[b] = 1f
        else fades[b] = ValueAnimator.ofFloat(glow[b], 0f).apply {
            startDelay = 80
            duration = 400
            addUpdateListener { glow[b] = it.animatedValue as Float; invalidate() }
            start()
        }
        haptics.play(if (down) Haptics.Kind.PRESS else Haptics.Kind.RELEASE)
        invalidate()
        onButton(b, down)
    }
}
