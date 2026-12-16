package it.cesa028.cassaforte.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * Legge al massimo [max] byte. Sostituisce `InputStream.readNBytes`, che su Android esiste solo dalla 13 (API 33):
 * con minSdk 26 farebbe chiudere l'app su Android 8–12.
 */
fun InputStream.readUpTo(max: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < max) {
        val n = read(buf, 0, minOf(buf.size, max - out.size()))
        if (n < 0) break
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
