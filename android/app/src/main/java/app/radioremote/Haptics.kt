package app.radioremote

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Drives the motor directly. View.performHapticFeedback is silenced when the
 * system "touch feedback" setting is off; HARDWARE_FEEDBACK usage isn't.
 */
class Haptics(ctx: Context) {
    enum class Kind { PRESS, RELEASE, DETENT, LIGHT }

    private val vibrator: Vibrator = ctx.getSystemService(VibratorManager::class.java).defaultVibrator

    private val attrs: VibrationAttributes? =
        if (Build.VERSION.SDK_INT >= 33) VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK) else null

    var enabled = true
    /** 0.2..1 */
    var strength = 1f
        set(v) { field = v; effects = Kind.entries.associateWith { build(it) } }

    private var effects: Map<Kind, VibrationEffect> = Kind.entries.associateWith { build(it) }

    private fun build(k: Kind): VibrationEffect {
        val prim = when (k) {
            Kind.PRESS -> VibrationEffect.Composition.PRIMITIVE_CLICK to 1f
            Kind.RELEASE -> VibrationEffect.Composition.PRIMITIVE_TICK to 0.6f
            Kind.DETENT -> VibrationEffect.Composition.PRIMITIVE_TICK to 1f
            Kind.LIGHT -> (if (Build.VERSION.SDK_INT >= 31) VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                           else VibrationEffect.Composition.PRIMITIVE_TICK) to 0.7f
        }
        if (vibrator.areAllPrimitivesSupported(prim.first)) {
            return VibrationEffect.startComposition().addPrimitive(prim.first, prim.second * strength).compose()
        }
        return VibrationEffect.createPredefined(
            if (k == Kind.PRESS) VibrationEffect.EFFECT_CLICK else VibrationEffect.EFFECT_TICK
        )
    }

    fun play(k: Kind) {
        if (!enabled) return
        val e = effects.getValue(k)
        if (attrs != null && Build.VERSION.SDK_INT >= 33) vibrator.vibrate(e, attrs) else vibrator.vibrate(e)
    }
}
