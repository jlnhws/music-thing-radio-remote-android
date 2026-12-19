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
