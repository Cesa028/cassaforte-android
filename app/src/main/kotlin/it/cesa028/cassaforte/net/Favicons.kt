package it.cesa028.cassaforte.net

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URL

/**
 * Icone dei siti: si scaricano dal sito stesso (mai da servizi terzi, che saprebbero quali siti hai) e si salvano CIFRATE
 * nell'archivio. Solo HTTPS, solo indirizzi pubblici (anche dopo un reindirizzamento), dimensioni massime; l'immagine
 * viene sempre ridecodificata e ridimensionata: non si salva mai il file originale. Stesse regole di favicons.py.
 */
object Favicons {
    const val ICON_PX = 64
    const val MAX_HTML = 300_000
    const val MAX_IMAGE = 500_000
    private const val USER_AGENT = "Mozilla/5.0 (compatible; Cassaforte-icons)"
    private val LINK = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val ATTR = Regex("""([a-zA-Z-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""")

    /** Equivalente di ipaddress.is_global: false per loopback, reti private, link-local, CGNAT, documentazione ecc. */
    fun isGlobal(a: InetAddress): Boolean {
        if (a.isAnyLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress || a.isSiteLocalAddress || a.isMulticastAddress) return false
        val b = a.address.map { it.toInt() and 0xff }
        if (a is Inet4Address) {
            val (x, y, z) = Triple(b[0], b[1], b[2])
            if (x == 0 || x >= 240 || x == 127) return false
            if (x == 100 && y in 64..127) return false                      // CGNAT
            if (x == 192 && y == 0 && z == 0) return false                   // 192.0.0.0/24
            if (x == 192 && y == 0 && z == 2) return false                   // TEST-NET-1
            if (x == 198 && (y == 18 || y == 19)) return false               // benchmark
            if (x == 198 && y == 51 && z == 100) return false                // TEST-NET-2
            if (x == 203 && y == 0 && z == 113) return false                 // TEST-NET-3
            return true
        }
        if (a is Inet6Address) {
            if ((b[0] and 0xfe) == 0xfc) return false                        // unique local fc00::/7
            if (b[0] == 0x20 && b[1] == 0x01 && b[2] == 0x0d && b[3] == 0xb8) return false   // documentazione
            if (b[0] == 0x20 && b[1] == 0x02) return false                                     // 6to4 (2002::/16): IPv4 dentro
            if (b[0] == 0x00 && b[1] == 0x64 && b[2] == 0xff && b[3] == 0x9b) return false     // NAT64 64:ff9b::/96
            if (b.take(10).all { it == 0 } && b[10] == 0xff && b[11] == 0xff)                // ::ffff:a.b.c.d
                return isGlobal(InetAddress.getByAddress(byteArrayOf(b[12].toByte(), b[13].toByte(), b[14].toByte(), b[15].toByte())))
            if (b.take(12).all { it == 0 }) return false                     // ::/96 e ::1
            if ((b[0] and 0xe0) != 0x20) return false                        // solo 2000::/3 è unicast globale
            return true
        }
        return false
    }

    fun isPublicHost(host: String): Boolean = try {
        val all = InetAddress.getAllByName(host)
        all.isNotEmpty() && all.all { isGlobal(it) }
    } catch (e: Exception) {
        false
    }

    fun okUrl(url: String): Boolean = try {
        val u = URI(url)
        u.scheme == "https" && !u.host.isNullOrEmpty() && (u.port == -1 || u.port == 443) && isPublicHost(u.host)
    } catch (e: Exception) {
        false
    }

    /** Scarica con reindirizzamenti controllati uno per uno (max 5). */
    private fun get(url: String, limit: Int, timeoutMs: Int = 6000, truncate: Boolean = false): ByteArray {
        var cur = url
        repeat(6) {
            if (!okUrl(cur)) throw java.io.IOException("indirizzo non consentito")
            val c = URL(cur).openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
                c.setRequestProperty("User-Agent", USER_AGENT); c.setRequestProperty("Accept", "*/*")
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: throw java.io.IOException("reindirizzamento non valido")
                    cur = URI(cur).resolve(loc).toString()
                    return@repeat
                }
                if (code != 200) throw java.io.IOException("HTTP $code")
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                c.inputStream.use { ins ->
                    while (out.size() <= limit) {
                        val n = ins.read(buf, 0, minOf(buf.size, limit + 1 - out.size()))
                        if (n < 0) break
                        out.write(buf, 0, n)
                    }
                }
                if (out.size() > limit) {
                    if (truncate) return out.toByteArray().copyOf(limit)     // pagine HTML lunghe: l'icona è nell'<head>
                    throw java.io.IOException("file troppo grande")
                }
                return out.toByteArray()
            } finally {
                c.disconnect()
            }
        }
        throw java.io.IOException("troppi reindirizzamenti")
    }

    /** Indirizzi delle icone dichiarate nella pagina (<link rel="icon">), le migliori per prime. */
    fun findIconUrls(html: String, base: String): List<String> {
        data class F(val a: Int, val b: Int, val url: String)
        val found = ArrayList<F>()
        for (tag in LINK.findAll(html).map { it.value }) {
            val attrs = ATTR.findAll(tag).associate { m ->
                m.groupValues[1].lowercase() to (m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } })
            }
            val rel = (attrs["rel"] ?: "").lowercase(); val href = (attrs["href"] ?: "").trim()
            if ("icon" !in rel || href.isEmpty() || href.startsWith("data:")) continue
            if (href.lowercase().substringBefore("?").endsWith(".svg")) continue    // non si decodificano
            val size = Regex("^(\\d+)x\\d+").find(attrs["sizes"] ?: "")?.groupValues?.get(1)?.toInt() ?: 0
            val abs = runCatching { URI(base).resolve(href).toString() }.getOrNull() ?: continue
            found.add(F(if ("apple" in rel) 0 else 1, if (size != 0) Math.abs(size - 64) else 999, abs))
        }
        return found.sortedWith(compareBy({ it.a }, { it.b }, { it.url })).map { it.url }
    }

    /** Riduzione in decodifica (potenza di 2): il lato più lungo resta almeno il doppio dell'icona. */
    fun sampleSize(w: Int, h: Int): Int {
        var sample = 1
        while (maxOf(w, h) / (sample * 2) >= ICON_PX * 2) sample *= 2
        return sample
    }

    /** Decodifica e riduce a PNG 64 px; null se non è un'immagine valida o è troppo piccola. */
    fun toPng(data: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (bounds.outWidth < 16 || bounds.outHeight < 16 || bounds.outWidth > 4096 || bounds.outHeight > 4096) return null
        // Mai a piena risoluzione: un'immagine enorme e leggera (una «bomba») esaurirebbe la memoria.
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
        val bmp = BitmapFactory.decodeByteArray(data, 0, data.size, opts) ?: return null
        val s = ICON_PX.toFloat() / maxOf(bmp.width, bmp.height)
        val scaled = Bitmap.createScaledBitmap(bmp, maxOf(1, (bmp.width * s).toInt()), maxOf(1, (bmp.height * s).toInt()), true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    /** PNG dell'icona del sito, oppure null. Mai eccezioni: un sito che non risponde non deve disturbare. */
    fun fetch(host: String): ByteArray? {
        if (host.isEmpty() || !okUrl("https://$host/")) return null
        var urls = listOf<String>()
        try {
            val page = get("https://$host/", MAX_HTML, truncate = true)
            urls = findIconUrls(String(page, Charsets.UTF_8), "https://$host/")
        } catch (e: Exception) { /* si prova comunque favicon.ico */ }
        urls = urls + listOf("https://$host/favicon.ico", "https://$host/apple-touch-icon.png")
        for (u in urls.take(5)) {
            try {
                toPng(get(u, MAX_IMAGE))?.let { return it }
            } catch (e: Exception) { continue } catch (e: OutOfMemoryError) { continue }
        }
        return null
    }
}
