package it.cesa028.cassaforte

import it.cesa028.cassaforte.crypto.Scrypt
import org.junit.Assert.assertEquals
import org.junit.Test

class ScryptTest {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test fun rfc7914_vector2() {
        val out = Scrypt.derive("password".toByteArray(), "NaCl".toByteArray(), 1024, 8, 16, 64)
        assertEquals("fdbabe1c9d3472007856e7190d01e9fe7c6ad7cbc8237830e77376634b3731622eaf30d92e22a3886ff109279d9830dac727afb94a83ee6d8360cbdfa2cc0640", hex(out))
    }

    @Test fun rfc7914_vector3() {
        val out = Scrypt.derive("pleaseletmein".toByteArray(), "SodiumChloride".toByteArray(), 16384, 8, 1, 64)
        assertEquals("7023bdcb3afd7348461c06cd81fd38ebfda8fbba904f8e3ea9b543f6545da1f2d5432955613f0fcf62d49705242a9af9e61e85dc0d651e40dfcf017b45575887", hex(out))
    }
}
