package app.radioremote

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.usb.UsbDevice
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

private const val USB_STATE = "android.hardware.usb.action.USB_STATE"

class MainActivity : Activity(), SensorEventListener {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var midi: MidiManager
    private lateinit var sensors: SensorManager
    private lateinit var panel: RemotePanel
    private lateinit var status: TextView
    private lateinit var dot: View
    private lateinit var settings: Settings
    private lateinit var sheet: SettingsSheet

    private val tilt = IntArray(4)
    private var lastTiltNs = 0L
    private var lastHeartbeat = 0L

    private var devices = listOf<MidiDeviceInfo>()
    private var device: MidiDevice? = null
    private var inPort: MidiInputPort? = null
    private var outPort: MidiOutputPort? = null

    private val framer = SysexFramer(::onSysex) { log("<- ${it.hex()}") }

    private val statusTick = object : Runnable {
        override fun run() {
            updateStatus()
            main.postDelayed(this, 250)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        midi = getSystemService(MidiManager::class.java)
        sensors = getSystemService(SensorManager::class.java)
        settings = Settings(this)
        setContentView(buildUi())
        settings.onChange = ::applySettings
        applySettings()
        hideSystemBars()
        midi.registerDeviceCallback(object : MidiManager.DeviceCallback() {
            override fun onDeviceAdded(info: MidiDeviceInfo) { log("+ ${name(info)}"); refresh(autoOpen = device == null) }
            override fun onDeviceRemoved(info: MidiDeviceInfo) {
                log("- ${name(info)}")
                if (device?.info?.id == info.id) close()
                refresh(autoOpen = false)
            }
        }, main)
        refresh(autoOpen = true)
        registerReceiver(usbState, IntentFilter(USB_STATE), RECEIVER_NOT_EXPORTED)
    }

    // hidden sticky broadcast; apps cant switch usb modes w/o MANAGE_USB, but can see the current one
    private var usbNotMidi = false
    private val usbState = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val was = usbNotMidi
            usbNotMidi = i.getBooleanExtra("connected", false) && !i.getBooleanExtra("midi", false)
            if (usbNotMidi && !was) showMidiDialog()
            if (!usbNotMidi) midiDialog?.dismiss()
            updateStatus()
        }
    }

    private var midiDialog: AlertDialog? = null

    private fun showMidiDialog() {
        if (midiDialog?.isShowing == true || isFinishing) return
        midiDialog = AlertDialog.Builder(this)
            .setTitle("switch usb to midi")
            .setMessage(
                "your phone is plugged in, but usb isn't set to midi, so radio music can't see it.\n\n" +
                "tap open settings, then usb, and choose midi."
            )
            .setPositiveButton("open settings") { _, _ -> openUsbSettings() }
            .setNegativeButton("later", null)
            .show()
    }

    // the usb mode screen itself needs MANAGE_USB, connected devices is the closest exported one
    private fun openUsbSettings() {
        val devices = Intent().setClassName("com.android.settings", "com.android.settings.Settings\$ConnectedDeviceDashboardActivity")
        try { startActivity(devices) } catch (e: Exception) {
            log("no connected devices screen: $e")
            startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
        }
    }

    override fun onResume() {
        super.onResume()
        sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
            sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        main.post(statusTick)
    }

    override fun onPause() {
        sensors.unregisterListener(this)
        main.removeCallbacks(statusTick)
        super.onPause()
    }

    override fun onDestroy() {
        midiDialog?.dismiss()
        unregisterReceiver(usbState)
        close()
        super.onDestroy()
    }

    // power key never reaches apps, so only the volume rocker can be mapped
    private fun keyButton(code: Int) = if (!settings.volKeys) -1 else when (code) {
        KeyEvent.KEYCODE_VOLUME_UP -> settings.volUp
        KeyEvent.KEYCODE_VOLUME_DOWN -> settings.volDown
        else -> -1
    }

    private fun applySettings() {
        panel.sizePct = settings.size
        panel.fillHeight = settings.fillHeight
        panel.vAlign = settings.vAlign
        panel.hAlign = settings.hAlign
        panel.haptics.enabled = settings.haptics
        panel.haptics.strength = settings.hapticStrength / 100f
        panel.relayout()
        if (!settings.tilt) tilt.fill(-1)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (sheet.shown) sheet.hide() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        val b = keyButton(code)
        if (b < 0) return super.onKeyDown(code, e)
        if (e.repeatCount == 0 && !sheet.shown) panel.press(b, true)
        return true
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean {
        val b = keyButton(code)
        if (b < 0) return super.onKeyUp(code, e)
        panel.press(b, false)
        return true
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        }
    }

    private fun buildUi(): View {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.rgb(18, 18, 18)) }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), 0, dp(10), dp(4))
            // edge to edge on sdk 35+: center the bar vertically on the camera hole
            setOnApplyWindowInsetsListener { v, insets ->
                val hole = insets.displayCutout?.boundingRectTop
                if (hole != null && !hole.isEmpty) {
                    v.setPadding(dp(10), 0, dp(10), 0)
                    v.minimumHeight = 2 * hole.centerY()
                }
                insets
            }
        }
        dot = View(this)
        strip.addView(dot, LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(8) })
        status = stripText("not connected").apply {
            setTextColor(Color.rgb(150, 150, 150))
            setOnClickListener { if (usbNotMidi && device == null) showMidiDialog() }
        }
        strip.addView(status, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val settingsButton = stripText("settings").apply {
            setPadding(dp(12), dp(8), dp(12), dp(8))
            glowOnPress(currentTextColor)
            setOnClickListener { if (sheet.shown) sheet.hide() else sheet.show() } }
        strip.addView(settingsButton, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        column.addView(strip)

        panel = RemotePanel(this,
            onFader = { i, v -> send(Protocol.cc(Protocol.FADER_CC + i, v)) },
            onButton = { i, down ->
                val n = Protocol.NOTES[i]
                val msg = if (down) Protocol.noteOn(n) else Protocol.noteOff(n)
                send(msg)
                log("-> ${msg.hex()}")
            })
        column.addView(panel, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(column)

        sheet = SettingsSheet(this, settings, ::portList, ::open, ::portName) { sheet.hide() }.apply { hide() }
        root.addView(sheet, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { gravity = Gravity.BOTTOM })
        root.post { sheet.layoutParams.height = (root.height * 0.62f).toInt(); sheet.requestLayout() }
        return root
    }

    private fun stripText(s: String) = TextView(this).apply {
        text = s
        textSize = 14f
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        setTextColor(Color.LTGRAY)
        setPadding(dp(4), dp(6), dp(4), dp(6))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun updateStatus() {
        val linked = device != null && SystemClock.uptimeMillis() - lastHeartbeat < 1500
        status.text = when {
            usbNotMidi && device == null -> "usb not in midi mode"
            device == null -> "no midi port"
            linked -> "connected"
            else -> "not connected"
        }
        dot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (linked) YELLOW else Color.rgb(80, 80, 80))
        }
        status.setTextColor(if (usbNotMidi && device == null) YELLOW else Color.rgb(150, 150, 150))
    }

    private fun portName() = device?.info?.let { name(it).substringBefore(" (") } ?: "-"

    private fun name(info: MidiDeviceInfo): String {
        val p = info.properties
        val n = p.getString(MidiDeviceInfo.PROPERTY_NAME) ?: p.getString(MidiDeviceInfo.PROPERTY_PRODUCT) ?: "?"
        val type = when (info.type) {
            MidiDeviceInfo.TYPE_USB -> "usb"
            MidiDeviceInfo.TYPE_VIRTUAL -> "virtual"
            MidiDeviceInfo.TYPE_BLUETOOTH -> "bt"
            else -> "?"
        }
        return "$n ($type in=${info.inputPortCount} out=${info.outputPortCount})"
    }

    private fun refresh(autoOpen: Boolean) {
        devices = midi.getDevicesForTransport(MidiManager.TRANSPORT_MIDI_BYTE_STREAM).toList()
        log("devices: ${devices.joinToString { name(it) }.ifEmpty { "none" }}")
        if (autoOpen && devices.isNotEmpty()) {
            // the peripheral port is usb with no usb device attached to us
            val i = devices.indexOfFirst {
                @Suppress("DEPRECATION")
                it.type == MidiDeviceInfo.TYPE_USB && it.properties.getParcelable<UsbDevice>(MidiDeviceInfo.PROPERTY_USB_DEVICE) == null
            }
            open(if (i >= 0) i else 0)
        }
    }

    /** Fresh port names plus the index of the open one (-1 if none). */
    private fun portList(): Pair<List<String>, Int> {
        refresh(autoOpen = false)
        val cur = devices.indexOfFirst { it.id == device?.info?.id }
        return devices.map { name(it).substringBefore(" (") } to cur
    }

    private fun open(i: Int) {
        close()
        val info = devices[i]
        midi.openDevice(info, { d ->
            if (d == null) { log("open failed: ${name(info)}"); return@openDevice }
            device = d
            inPort = if (info.inputPortCount > 0) d.openInputPort(0) else null
            outPort = if (info.outputPortCount > 0) d.openOutputPort(0) else null
            outPort?.connect(object : MidiReceiver() {
                override fun onSend(msg: ByteArray, off: Int, count: Int, ts: Long) {
                    val copy = msg.copyOfRange(off, off + count)
                    main.post { framer.feed(copy, 0, copy.size) }
                }
            })
            log("opened ${name(info)} send=${inPort != null} recv=${outPort != null}")
            updateStatus()
        }, main)
    }

    private fun close() {
        outPort?.close(); inPort?.close(); device?.close()
        outPort = null; inPort = null; device = null
    }

    private fun send(bytes: ByteArray) {
        val p = inPort ?: return
        try { p.send(bytes, 0, bytes.size) } catch (e: Exception) { log("send failed: $e") }
    }

    private fun onSysex(msg: ByteArray) {
        val reply = Protocol.replyFor(msg, panel.values)
        if (msg.size > 4 && msg[4].toInt() == 0x21) lastHeartbeat = SystemClock.uptimeMillis()
        log("<- ${msg.hex()}${if (reply == null) " (ignored)" else ""}")
        if (reply != null) {
            send(reply)
            log("-> ${reply.copyOfRange(0, minOf(16, reply.size)).hex()}${if (reply.size > 16) " ..." else ""}")
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (!settings.tilt || e.timestamp - lastTiltNs < 10_000_000) return
        lastTiltNs = e.timestamp
        val s = if (settings.flipTilt) -1f else 1f
        val x = s * e.values[0]; val y = s * e.values[1]
        val full = SensorManager.GRAVITY_EARTH * kotlin.math.sin(Math.toRadians(settings.tiltAngle.toDouble())).toFloat()
        fun scale(v: Float) = ((v / full).coerceIn(0f, 1f) * 127).toInt()
        val next = intArrayOf(scale(y), scale(-y), scale(x), scale(-x))
        for (i in 0 until 4) if (next[i] != tilt[i]) {
            tilt[i] = next[i]
            send(Protocol.cc(Protocol.GESTURE_CC + i, next[i]))
        }
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) = Unit

    private fun log(s: String) {
        Log.d("8mu", s)
    }

    private companion object {
        const val YELLOW = 0xFFF5E400.toInt()
    }
}
