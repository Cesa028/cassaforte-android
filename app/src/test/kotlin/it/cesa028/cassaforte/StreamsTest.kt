package it.cesa028.cassaforte

import it.cesa028.cassaforte.data.readUpTo
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream

class StreamsTest {
    @Test fun readUpTo() {
        val data = ByteArray(20000) { (it % 251).toByte() }
        assertArrayEquals(data, ByteArrayInputStream(data).readUpTo(50000))       // file più corto del limite
        assertEquals(10001, ByteArrayInputStream(data).readUpTo(10001).size)       // si ferma al limite
        assertArrayEquals(data.copyOf(10001), ByteArrayInputStream(data).readUpTo(10001))
        assertEquals(0, ByteArrayInputStream(ByteArray(0)).readUpTo(10).size)
    }
}
