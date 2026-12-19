package app.radioremote

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

/** Bottom sheet with all settings; everything applies live. Flick down (from scroll top) to close. */
class SettingsSheet(
    ctx: Context,
    private val s: Settings,
    private val ports: () -> Pair<List<String>, Int>,
    private val pickPort: (Int) -> Unit,
    private val portName: () -> String,
    private val onDone: () -> Unit,
) : ScrollView(ctx) {
    private val yellow = 0xFFF5E400.toInt()
    private val condensed = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val col = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(10), dp(20), dp(24))
    }
    private lateinit var portText: TextView
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var downY = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var vel = 0f // px/s, raw coords since the view itself moves
    private var dragging = false

    init {
        background = GradientDrawable().apply {
            setColor(Color.rgb(28, 28, 28))
            cornerRadii = floatArrayOf(dp(18f), dp(18f), dp(18f), dp(18f), 0f, 0f, 0f, 0f)
        }
        isClickable = true // don't leak touches to the panel below
        addView(col)

        val grip = View(ctx).apply {
            background = GradientDrawable().apply { cornerRadius = dp(3f); setColor(Color.rgb(90, 90, 90)) }
        }
        col.addView(grip, LinearLayout.LayoutParams(dp(44), dp(5)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(6) })
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(text("settings", 22f, Color.WHITE), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        head.addView(text("done", 18f, yellow).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
            glowOnPress(yellow)
            setOnClickListener { onDone() }
        })
        col.addView(head)

        section("midi")
        portRow()

        section("layout")
        // fill takes the whole screen, so size + alignment only matter when it's off
        val sized = listOf(
            slider("size", 50, 100, s.size, { "$it%" }) { s.size = it },
            choice("vertical", listOf("top", "center", "bottom"), s.vAlign) { s.vAlign = it },
            choice("horizontal", listOf("left", "center", "right"), s.hAlign) { s.hAlign = it },
        )
        check("fill screen", s.fillHeight, sized, above = true, disableWhenOn = true) { s.fillHeight = it }

        section("haptics")
        val strength = listOf(slider("strength", 20, 100, s.hapticStrength, { "$it%" }) { s.hapticStrength = it })
        check("haptic feedback", s.haptics, strength, above = true) { s.haptics = it }

        section("volume keys")
        val opts = listOf("none", "pause", "play", "gyro", "pulse")
        val keys = listOf(
            choice("vol up", opts, s.volUp + 1) { s.volUp = it - 1 },
            choice("vol down", opts, s.volDown + 1) { s.volDown = it - 1 },
        )
        check("use volume keys", s.volKeys, keys, above = true) { s.volKeys = it }

        section("gyro")
        val tiltRows = listOf(
            slider("max angle", 15, 90, s.tiltAngle, { "$it°" }) { s.tiltAngle = it },
            check("invert", s.flipTilt) { s.flipTilt = it },
        )
        check("enabled", s.tilt, tiltRows, above = true) { s.tilt = it }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun dp(v: Float) = v * resources.displayMetrics.density

    private fun text(t: String, size: Float, color: Int) = TextView(context).apply {
        text = t; textSize = size; typeface = condensed; setTextColor(color)
    }

    private fun section(t: String) {
        col.addView(text(t.uppercase(), 13f, yellow).apply { setPadding(0, dp(18), 0, dp(4)) })
    }

    private fun row(label: String): LinearLayout {
        val r = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        r.addView(text(label, 16f, Color.LTGRAY), LinearLayout.LayoutParams(dp(96), WRAP_CONTENT))
        col.addView(r)
        return r
    }

    private fun portRow() {
        val r = row("port")
        portText = text("", 15f, Color.WHITE).apply {
            setPadding(dp(12), dp(9), dp(12), dp(9))
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
            background = GradientDrawable().apply { cornerRadius = dp(8f); setColor(Color.rgb(48, 48, 48)) }
            setOnClickListener { v ->
                val (names, cur) = ports()
                val m = PopupMenu(context, v)
                if (names.isEmpty()) m.menu.add("no ports found").isEnabled = false
                names.forEachIndexed { i, n -> m.menu.add(0, i, i, n).apply { isCheckable = true; isChecked = i == cur } }
                m.setOnMenuItemClickListener {
                    pickPort(it.itemId)
                    // opening is async, re-read the name once it's done
                    postDelayed(::refreshPort, 400)
                    true
                }
                m.show()
            }
        }
        refreshPort()
        r.addView(portText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
    }

    private fun refreshPort() { portText.text = "${portName()}  ▾" }

    private fun choice(label: String, options: List<String>, selected: Int, onPick: (Int) -> Unit): LinearLayout {
        val r = row(label)
        val group = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val cells = options.map { o -> text(o, 15f, Color.WHITE).apply { gravity = Gravity.CENTER; setPadding(dp(4), dp(9), dp(4), dp(9)) } }
        fun paint(sel: Int) = cells.forEachIndexed { i, c ->
            c.setTextColor(if (i == sel) Color.BLACK else Color.LTGRAY)
            c.background = GradientDrawable().apply {
                cornerRadius = dp(8f)
                setColor(if (i == sel) yellow else Color.rgb(48, 48, 48))
            }
        }
        cells.forEachIndexed { i, c ->
            c.setOnClickListener { paint(i); onPick(i) }
            group.addView(c, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { if (i > 0) leftMargin = dp(4) })
        }
        paint(selected)
        r.addView(group, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        return r
    }

    private fun slider(label: String, min: Int, max: Int, value: Int, fmt: (Int) -> String, onSet: (Int) -> Unit): LinearLayout {
        val r = row(label)
        val readout = text(fmt(value), 15f, Color.WHITE).apply { gravity = Gravity.END }
        val bar = SeekBar(context).apply {
            this.max = max - min
            progress = value - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    readout.text = fmt(p + min); onSet(p + min)
                }
                override fun onStartTrackingTouch(sb: SeekBar) = Unit
                override fun onStopTrackingTouch(sb: SeekBar) = Unit
            })
        }
        r.addView(bar, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        r.addView(readout, LinearLayout.LayoutParams(dp(64), WRAP_CONTENT))
        return r
    }

    /** Switch row; [deps] get greyed out and disabled while it's off. [above] puts it before the deps. */
    private fun check(label: String, value: Boolean, deps: List<View> = emptyList(), above: Boolean = false, disableWhenOn: Boolean = false, onSet: (Boolean) -> Unit): LinearLayout {
        val r = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
        }
        r.addView(text(label, 16f, Color.LTGRAY), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val sw = Toggle(context, value)
        r.addView(sw, LinearLayout.LayoutParams(dp(48), dp(28)))
        fun apply(on: Boolean) {
            val en = on != disableWhenOn
            deps.forEach { setEnabledDeep(it, en); it.alpha = if (en) 1f else 0.35f }
        }
        r.setOnClickListener { sw.toggle(); apply(sw.on); onSet(sw.on) }
        if (above) col.addView(r, col.indexOfChild(deps.first())) else col.addView(r)
        apply(value)
        return r
    }

    /** Pill switch, thumb slides left (off) to right (on). */
    private inner class Toggle(ctx: Context, var on: Boolean) : View(ctx) {
        private var t = if (on) 1f else 0f
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val eval = android.animation.ArgbEvaluator()

        fun toggle() {
            on = !on
            android.animation.ValueAnimator.ofFloat(t, if (on) 1f else 0f).apply {
                duration = 160
                addUpdateListener { t = it.animatedValue as Float; invalidate() }
                start()
            }
        }

        override fun onDraw(c: android.graphics.Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val r = h / 2
            p.color = eval.evaluate(t, Color.rgb(64, 64, 64), yellow) as Int
            c.drawRoundRect(0f, 0f, w, h, r, r, p)
            val pad = dp(3f)
            p.color = eval.evaluate(t, Color.rgb(170, 170, 170), Color.rgb(28, 28, 28)) as Int
            c.drawCircle(r + (w - h) * t, r, r - pad, p)
        }
    }

    private fun setEnabledDeep(v: View, en: Boolean) {
        v.isEnabled = en
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) setEnabledDeep(v.getChildAt(i), en)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        track(e)
        return startDrag(e) || super.onInterceptTouchEvent(e)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        track(e)
        if (!dragging && !startDrag(e)) return super.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> translationY = (e.rawY - downY - slop).coerceAtLeast(0f)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
                val flung = e.actionMasked == MotionEvent.ACTION_UP && vel > dp(800f)
                if (flung || translationY > height * 0.3f) {
                    animate().translationY(height.toFloat()).setDuration(150).withEndAction(onDone).start()
                } else {
                    animate().translationY(0f).setDuration(150).start()
                }
            }
        }
        return true
    }

    private fun track(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downY = e.rawY; vel = 0f; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                val dt = (e.eventTime - lastT).coerceAtLeast(1)
                vel = 0.6f * vel + 0.4f * (e.rawY - lastY) * 1000f / dt
            }
        }
        lastY = e.rawY; lastT = e.eventTime
    }

    private fun startDrag(e: MotionEvent): Boolean {
        if (!dragging && e.actionMasked == MotionEvent.ACTION_MOVE && scrollY == 0 && e.rawY - downY > slop) {
            dragging = true
            parent?.requestDisallowInterceptTouchEvent(true)
        }
        return dragging
    }

    fun show() { refreshPort(); animate().cancel(); translationY = 0f; visibility = View.VISIBLE }
    fun hide() { animate().cancel(); translationY = 0f; visibility = View.GONE }
    val shown get() = visibility == View.VISIBLE
}
