package app.radioremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProtocolTest {
    private fun b(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun heartbeat() {
        val r = Protocol.replyFor(b(0xF0, 0x7D, 0, 0, 0x21, 0xF7), IntArray(8))!!
        assertEquals("F0 7D 00 00 20 06 01 05 02 20 F7", r.hex())
    }

    @Test fun faders() {
        val r = Protocol.replyFor(b(0xF0, 0x7D, 0, 0, 0x12, 0xF7), IntArray(8) { it * 10 })!!
        assertEquals("F0 7D 00 00 12 00 0A 14 1E 28 32 3C 46 F7", r.hex())
        assert(r.size >= 13) // radio music wants >= 13
    }

    @Test fun configIs122Bytes() {
        val r = Protocol.configReply()
        assertEquals(122, r.size)
        assertEquals(0x0F, r[4].toInt())
    }

    // Expected bytes follow 8mu v1.5.2 midi.cpp / config_model.cpp with the default bank (channel 1).
    @Test fun matches8muDefaults() {
        for (i in 0 until 8) assertEquals(b(0xB0, 34 + i, 77).hex(), Protocol.cc(Protocol.FADER_CC + i, 77).hex())
        for (i in 0 until 4) assertEquals(b(0xB0, 42 + i, 77).hex(), Protocol.cc(Protocol.GESTURE_CC + i, 77).hex())
        for (n in intArrayOf(36, 48, 60, 72)) {
            assertEquals(b(0x90, n, 64).hex(), Protocol.noteOn(n).hex())
            assertEquals(b(0x80, n, 0).hex(), Protocol.noteOff(n).hex())
        }
        val bank = ArrayList<Int>()
        repeat(2) { repeat(16) { bank += 1 }; repeat(16) { bank += 34 + it } }
        repeat(2) { for (n in intArrayOf(36, 48, 60, 72)) bank += listOf(1, 0, n, 64) }
        // the SAMD21 build stamps "SAMD" into device bytes 9-12; we leave them zero
        val dev = listOf(1, 0, 0, 0, 0, 0, 0, 1) + List(8) { 0 }
        val want = listOf(0xF0, 0x7D, 0, 0, 0x0F, 6, 1, 5, 2) + dev + bank + 0xF7
        assertEquals(b(*want.toIntArray()).hex(), Protocol.configReply().hex())
    }

    @Test fun otherSysexIgnored() {
        assertNull(Protocol.replyFor(b(0xF0, 0x7D, 0, 0, 0x1A, 0xF7), IntArray(8)))
        assertNull(Protocol.replyFor(b(0xF0, 0x41, 0, 0, 0x21, 0xF7), IntArray(8)))
    }

    @Test fun framerAcrossChunks() {
        val got = mutableListOf<String>()
        val other = mutableListOf<String>()
        val f = SysexFramer({ got += it.hex() }, { other += it.hex() })
        f.feed(b(0xF0, 0x7D, 0), 0, 3)
        f.feed(b(0, 0x21, 0xF7, 0xF0, 0x7D), 0, 5)
        f.feed(b(0, 0, 0x12, 0xF7), 0, 4)
        f.feed(b(0xB0, 0x22, 0x40), 0, 3)
        assertEquals(listOf("F0 7D 00 00 21 F7", "F0 7D 00 00 12 F7"), got)
        assertEquals(listOf("B0 22 40"), other)
    }
}
