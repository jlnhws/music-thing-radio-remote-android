package app.radioremote

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.widget.TextView

/** Same press look as the panel buttons: yellow pill + dark text while held, fades out after release. */
@SuppressLint("ClickableViewAccessibility")
fun TextView.glowOnPress(base: Int) {
    val yellow = 0xFFF5E400.toInt()
    val ink = Color.rgb(28, 28, 28)
    val bg = GradientDrawable().apply { cornerRadius = 999f; setColor(yellow); alpha = 0 }
    background = bg
    setTextColor(base)
    var fade: ValueAnimator? = null
    fun set(g: Float) {
        bg.alpha = (g * 255).toInt()
        setTextColor(ArgbEvaluator().evaluate(g, base, ink) as Int)
    }
    setOnTouchListener { _, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { fade?.cancel(); set(1f) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                fade?.cancel()
                fade = ValueAnimator.ofFloat(1f, 0f).apply {
                    startDelay = 80
                    duration = 400
                    addUpdateListener { set(it.animatedValue as Float) }
                    start()
                }
            }
        }
        false // let the click listener still fire
    }
}
