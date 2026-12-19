package app.radioremote

// 8mu fw 1.5.2 defaults, see 8mu.md
object Protocol {
    const val CH = 0
    const val FADER_CC = 34
    const val GESTURE_CC = 42
    val NOTES = intArrayOf(36, 48, 60, 72)
    private val HEADER = byteArrayOf(0xF0.toByte(), 0x7D, 0x00, 0x00)
    private val VERSION = byteArrayOf(0x06, 0x01, 0x05, 0x02)

    fun cc(cc: Int, v: Int) = byteArrayOf((0xB0 or CH).toByte(), cc.toByte(), v.toByte())
    fun noteOn(n: Int) = byteArrayOf((0x90 or CH).toByte(), n.toByte(), 64)
    fun noteOff(n: Int) = byteArrayOf((0x80 or CH).toByte(), n.toByte(), 0)

    private fun sysex(cmd: Int, payload: ByteArray) =
        HEADER + byteArrayOf(cmd.toByte()) + payload + byteArrayOf(0xF7.toByte())

    fun heartbeatReply() = sysex(0x20, VERSION + byteArrayOf(0x20))

    fun faderReply(vals: IntArray) = sysex(0x12, ByteArray(8) { vals[it].toByte() })

    fun configReply(): ByteArray {
        val dev = ByteArray(16).also { it[0] = 1; it[7] = 1 }
        val bank = ArrayList<Byte>()
        repeat(2) {
            repeat(16) { bank += 1 }
            repeat(16) { bank += (FADER_CC + it).toByte() }
        }
        repeat(2) { for (n in NOTES) bank += listOf<Byte>(1, 0, n.toByte(), 64) }
        return sysex(0x0F, VERSION + dev + bank.toByteArray())
    }

    /** Reply for an incoming 8mu sysex, or null if we don't answer it. */
    fun replyFor(msg: ByteArray, faders: IntArray): ByteArray? {
        if (msg.size < 6 || !msg.copyOfRange(0, 4).contentEquals(HEADER)) return null
        return when (msg[4].toInt()) {
            0x21 -> heartbeatReply()
            0x12 -> faderReply(faders)
            0x1F -> configReply()
            else -> null
        }
    }
}

/** Splits a raw midi byte stream into sysex messages; Android hands us arbitrary chunks. */
class SysexFramer(private val onSysex: (ByteArray) -> Unit, private val onOther: (ByteArray) -> Unit) {
    private val buf = java.io.ByteArrayOutputStream()
    private var inSysex = false

    fun feed(data: ByteArray, off: Int, len: Int) {
        var touched = inSysex
        for (i in off until off + len) {
            val b = data[i].toInt() and 0xFF
            when {
                b == 0xF0 -> { buf.reset(); buf.write(b); inSysex = true; touched = true }
                inSysex && b == 0xF7 -> { buf.write(b); inSysex = false; onSysex(buf.toByteArray()) }
                inSysex && b >= 0xF8 -> Unit // realtime can interleave
                inSysex && b >= 0x80 -> { inSysex = false; buf.reset() }
                inSysex -> buf.write(b)
            }
        }
        if (!touched) onOther(data.copyOfRange(off, off + len))
    }
}

fun ByteArray.hex() = joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
