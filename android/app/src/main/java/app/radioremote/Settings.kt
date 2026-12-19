package app.radioremote

import android.content.Context

/** Persisted user prefs. Setters notify [onChange] so the UI can apply them live. */
class Settings(ctx: Context) {
    private val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    var onChange: () -> Unit = {}

    private fun int(key: String, def: Int) = p.getInt(key, def)
    private fun bool(key: String, def: Boolean) = p.getBoolean(key, def)
    private fun put(key: String, v: Int) { p.edit().putInt(key, v).apply(); onChange() }
    private fun put(key: String, v: Boolean) { p.edit().putBoolean(key, v).apply(); onChange() }

    /** Panel width as % of the screen. */
    var size: Int get() = int("size", 100); set(v) = put("size", v)
    /** Spread rows out to use the full height. */
    var fillHeight: Boolean get() = bool("fill", true); set(v) = put("fill", v)
    /** 0 top, 1 center, 2 bottom */
    var vAlign: Int get() = int("valign", 1); set(v) = put("valign", v)
    /** 0 left, 1 center, 2 right */
    var hAlign: Int get() = int("halign", 1); set(v) = put("halign", v)
    /** Fader value 0 sits on the right instead of the left. */

    var haptics: Boolean get() = bool("haptics", true); set(v) = put("haptics", v)
    /** 20..100 */
    var hapticStrength: Int get() = int("hstrength", 100); set(v) = put("hstrength", v)

    /** Button index 0..3 (pause, reset, gyro, pulse) or -1 for none. */
    var volKeys: Boolean get() = bool("volkeys", true); set(v) = put("volkeys", v)
    var volUp: Int get() = int("keyup", 1); set(v) = put("keyup", v)
    var volDown: Int get() = int("keydown", 2); set(v) = put("keydown", v)

    var tilt: Boolean get() = bool("tilt", true); set(v) = put("tilt", v)
    /** Tilt in % of 1 g that maps to 127; lower = more sensitive. 25..100 */
    /** Tilt angle (deg) that reaches 127. 90 = 1 g, same as a real 8mu. */
    var tiltAngle: Int get() = int("tangle", 90); set(v) = put("tangle", v)
    var flipTilt: Boolean get() = bool("flip", false); set(v) = put("flip", v)
}
