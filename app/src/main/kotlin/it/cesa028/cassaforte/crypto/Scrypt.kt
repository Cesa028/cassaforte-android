package it.cesa028.cassaforte.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * scrypt (RFC 7914) senza librerie esterne: identico a quello usato dal PC (cryptography/OpenSSL).
 * Verificato con i vettori di prova dell'RFC e con archivi creati dall'app desktop (vedi i test).
 */
object Scrypt {
    fun derive(password: ByteArray, salt: ByteArray, n: Int, r: Int, p: Int, dkLen: Int = 32): ByteArray {
        require(n > 1 && n and (n - 1) == 0 && r >= 1 && p >= 1) { "parametri scrypt non validi" }
        require(password.isNotEmpty()) { "password vuota" }
        val b = pbkdf2Once(password, salt, p * 128 * r)
        val words = 32 * r
        val v = IntArray(words * n)
        val x = IntArray(words)
        val y = IntArray(words)
        try {
            for (i in 0 until p) romix(b, i * 128 * r, r, n, v, x, y)
            return pbkdf2Once(password, b, dkLen)
        } finally {           // niente stato intermedio della derivazione lasciato in memoria
            v.fill(0); x.fill(0); y.fill(0); b.fill(0)
        }
    }

    /** PBKDF2-HMAC-SHA256 con una sola iterazione (è ciò che serve a scrypt). */
    private fun pbkdf2Once(password: ByteArray, salt: ByteArray, len: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(password, "HmacSHA256"))
        val out = ByteArray(len)
        var pos = 0
        var block = 1
        while (pos < len) {
            mac.update(salt)
            mac.update(byteArrayOf((block ushr 24).toByte(), (block ushr 16).toByte(), (block ushr 8).toByte(), block.toByte()))
            val t = mac.doFinal()
            val c = minOf(t.size, len - pos)
            System.arraycopy(t, 0, out, pos, c)
            pos += c
            block++
        }
        return out
    }

    private fun romix(b: ByteArray, off: Int, r: Int, n: Int, v: IntArray, x: IntArray, y: IntArray) {
        val words = 32 * r
        for (i in 0 until words) {
            val o = off + 4 * i
            x[i] = (b[o].toInt() and 0xff) or ((b[o + 1].toInt() and 0xff) shl 8) or
                ((b[o + 2].toInt() and 0xff) shl 16) or ((b[o + 3].toInt() and 0xff) shl 24)
        }
        for (i in 0 until n) {
            System.arraycopy(x, 0, v, i * words, words)
            blockMix(x, y, r)
        }
        for (i in 0 until n) {
            val j = x[(2 * r - 1) * 16] and (n - 1)
            val base = j * words
            for (k in 0 until words) x[k] = x[k] xor v[base + k]
            blockMix(x, y, r)
        }
        for (i in 0 until words) {
            val o = off + 4 * i
            val w = x[i]
            b[o] = w.toByte(); b[o + 1] = (w ushr 8).toByte(); b[o + 2] = (w ushr 16).toByte(); b[o + 3] = (w ushr 24).toByte()
        }
    }

    private fun blockMix(b: IntArray, y: IntArray, r: Int) {
        var x0 = b[(2 * r - 1) * 16]; var x1 = b[(2 * r - 1) * 16 + 1]; var x2 = b[(2 * r - 1) * 16 + 2]; var x3 = b[(2 * r - 1) * 16 + 3]
        var x4 = b[(2 * r - 1) * 16 + 4]; var x5 = b[(2 * r - 1) * 16 + 5]; var x6 = b[(2 * r - 1) * 16 + 6]; var x7 = b[(2 * r - 1) * 16 + 7]
        var x8 = b[(2 * r - 1) * 16 + 8]; var x9 = b[(2 * r - 1) * 16 + 9]; var x10 = b[(2 * r - 1) * 16 + 10]; var x11 = b[(2 * r - 1) * 16 + 11]
        var x12 = b[(2 * r - 1) * 16 + 12]; var x13 = b[(2 * r - 1) * 16 + 13]; var x14 = b[(2 * r - 1) * 16 + 14]; var x15 = b[(2 * r - 1) * 16 + 15]
        for (i in 0 until 2 * r) {
            val o = i * 16
            x0 = x0 xor b[o]; x1 = x1 xor b[o + 1]; x2 = x2 xor b[o + 2]; x3 = x3 xor b[o + 3]
            x4 = x4 xor b[o + 4]; x5 = x5 xor b[o + 5]; x6 = x6 xor b[o + 6]; x7 = x7 xor b[o + 7]
            x8 = x8 xor b[o + 8]; x9 = x9 xor b[o + 9]; x10 = x10 xor b[o + 10]; x11 = x11 xor b[o + 11]
            x12 = x12 xor b[o + 12]; x13 = x13 xor b[o + 13]; x14 = x14 xor b[o + 14]; x15 = x15 xor b[o + 15]
            // Salsa20/8 su copie locali
            var a0 = x0; var a1 = x1; var a2 = x2; var a3 = x3; var a4 = x4; var a5 = x5; var a6 = x6; var a7 = x7
            var a8 = x8; var a9 = x9; var a10 = x10; var a11 = x11; var a12 = x12; var a13 = x13; var a14 = x14; var a15 = x15
            repeat(4) {
                a4 = a4 xor Integer.rotateLeft(a0 + a12, 7); a8 = a8 xor Integer.rotateLeft(a4 + a0, 9)
                a12 = a12 xor Integer.rotateLeft(a8 + a4, 13); a0 = a0 xor Integer.rotateLeft(a12 + a8, 18)
                a9 = a9 xor Integer.rotateLeft(a5 + a1, 7); a13 = a13 xor Integer.rotateLeft(a9 + a5, 9)
                a1 = a1 xor Integer.rotateLeft(a13 + a9, 13); a5 = a5 xor Integer.rotateLeft(a1 + a13, 18)
                a14 = a14 xor Integer.rotateLeft(a10 + a6, 7); a2 = a2 xor Integer.rotateLeft(a14 + a10, 9)
                a6 = a6 xor Integer.rotateLeft(a2 + a14, 13); a10 = a10 xor Integer.rotateLeft(a6 + a2, 18)
                a3 = a3 xor Integer.rotateLeft(a15 + a11, 7); a7 = a7 xor Integer.rotateLeft(a3 + a15, 9)
                a11 = a11 xor Integer.rotateLeft(a7 + a3, 13); a15 = a15 xor Integer.rotateLeft(a11 + a7, 18)
                a1 = a1 xor Integer.rotateLeft(a0 + a3, 7); a2 = a2 xor Integer.rotateLeft(a1 + a0, 9)
                a3 = a3 xor Integer.rotateLeft(a2 + a1, 13); a0 = a0 xor Integer.rotateLeft(a3 + a2, 18)
                a6 = a6 xor Integer.rotateLeft(a5 + a4, 7); a7 = a7 xor Integer.rotateLeft(a6 + a5, 9)
                a4 = a4 xor Integer.rotateLeft(a7 + a6, 13); a5 = a5 xor Integer.rotateLeft(a4 + a7, 18)
                a11 = a11 xor Integer.rotateLeft(a10 + a9, 7); a8 = a8 xor Integer.rotateLeft(a11 + a10, 9)
                a9 = a9 xor Integer.rotateLeft(a8 + a11, 13); a10 = a10 xor Integer.rotateLeft(a9 + a8, 18)
                a12 = a12 xor Integer.rotateLeft(a15 + a14, 7); a13 = a13 xor Integer.rotateLeft(a12 + a15, 9)
                a14 = a14 xor Integer.rotateLeft(a13 + a12, 13); a15 = a15 xor Integer.rotateLeft(a14 + a13, 18)
            }
            x0 += a0; x1 += a1; x2 += a2; x3 += a3; x4 += a4; x5 += a5; x6 += a6; x7 += a7
            x8 += a8; x9 += a9; x10 += a10; x11 += a11; x12 += a12; x13 += a13; x14 += a14; x15 += a15
            val d = (if (i % 2 == 0) i / 2 else r + i / 2) * 16
            y[d] = x0; y[d + 1] = x1; y[d + 2] = x2; y[d + 3] = x3; y[d + 4] = x4; y[d + 5] = x5; y[d + 6] = x6; y[d + 7] = x7
            y[d + 8] = x8; y[d + 9] = x9; y[d + 10] = x10; y[d + 11] = x11; y[d + 12] = x12; y[d + 13] = x13; y[d + 14] = x14; y[d + 15] = x15
        }
        System.arraycopy(y, 0, b, 0, 32 * r)
    }
}
