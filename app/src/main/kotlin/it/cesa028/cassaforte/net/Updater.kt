package it.cesa028.cassaforte.net

import it.cesa028.cassaforte.data.readUpTo
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/**
 * Aggiornamenti: legge l'ultima release di GitHub, scarica l'APK e ne verifica nome, indirizzo, dimensione e SHA-256.
 * Stesse verifiche dell'app per Windows. La richiesta contiene solo un User-Agent fisso: nessun dato dell'utente.
 * Android stesso rifiuta un APK firmato con una chiave diversa da quella dell'app installata.
 */
object Updater {
    const val REPO = "Cesa028/cassaforte-android"
    const val API_LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"
    private val ALLOWED_HOSTS = setOf("api.github.com", "github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")
    const val MAX_SIZE = 150L * 1024 * 1024
    private const val USER_AGENT = "Cassaforte-Android-updater"
    private val VERSION = Regex("^v?(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
    private val DIGEST = Regex("^sha256:([0-9a-f]{64})$")

    class UpdateError(message: String, cause: Throwable? = null) : Exception(message, cause)
    class Cancelled : Exception("Scaricamento annullato.")

    data class Update(val version: String, val name: String, val url: String, val size: Long, val sha256: String, val notesUrl: String)

    fun parseVersion(text: String?): List<Int>? = VERSION.matchEntire((text ?: "").trim())?.groupValues?.drop(1)?.map { it.toInt() }

    private fun cmp(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until 3) if (a[i] != b[i]) return a[i].compareTo(b[i])
        return 0
    }

    fun hostOk(url: String): Boolean = runCatching {
        val u = URI(url); u.scheme == "https" && (u.host ?: "").lowercase() in ALLOWED_HOSTS && (u.port == -1 || u.port == 443)
    }.getOrDefault(false)

    /** Dal JSON di una release ricava l'aggiornamento, oppure null se non è più nuova. Controlla tutto ciò che si scarica. */
    fun pickUpdate(doc: JSONObject, current: String): Update? {
        if (doc.optBoolean("draft") || doc.optBoolean("prerelease")) return null
        val tag = doc.optString("tag_name")
        val new = parseVersion(tag); val cur = parseVersion(current)
        if (new == null || cur == null) throw UpdateError("Numero di versione non riconosciuto.")
        if (cmp(new, cur) <= 0) return null
        val ver = new.joinToString(".")
        val name = "Cassaforte-$ver.apk"
        val expected = "https://github.com/$REPO/releases/download/$tag/$name"
        val assets = doc.optJSONArray("assets")
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            if (a.optString("name") != name) continue
            val size = a.optLong("size", -1)
            val m = DIGEST.matchEntire(a.optString("digest"))
            if (a.optString("browser_download_url") != expected || size <= 0 || size > MAX_SIZE || m == null)
                throw UpdateError("La release non contiene un APK verificabile: scaricalo dal sito del progetto.")
            return Update(ver, name, expected, size, m.groupValues[1], doc.optString("html_url").ifEmpty { RELEASES_PAGE })
        }
        throw UpdateError("La nuova versione non ha un APK per Android.")
    }

    private fun open(url: String, timeoutMs: Int): HttpURLConnection {
        var cur = url
        repeat(6) {
            if (!hostOk(cur)) throw UpdateError("Indirizzo di download non attendibile.")
            val c = URL(cur).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
            c.setRequestProperty("User-Agent", USER_AGENT); c.setRequestProperty("Accept", "application/octet-stream, application/json")
            try {
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: throw UpdateError("Indirizzo di download non attendibile.")
                    c.disconnect(); cur = URI(cur).resolve(loc).toString(); return@repeat
                }
                if (code != 200) { c.disconnect(); throw UpdateError("GitHub ha risposto con un errore ($code). Riprova più tardi.") }
                return c
            } catch (e: IOException) {
                c.disconnect()
                throw UpdateError("Non riesco a contattare GitHub. Controlla la connessione a Internet.", e)
            }
        }
        throw UpdateError("Troppi reindirizzamenti.")
    }

    fun check(current: String): Update? {
        val c = open(API_LATEST, 15000)
        try {
            val raw = c.inputStream.use { it.readUpTo(2_000_000) }
            val doc = try { JSONObject(String(raw, Charsets.UTF_8)) } catch (e: Exception) { throw UpdateError("La risposta di GitHub non è valida.", e) }
            return pickUpdate(doc, current)
        } finally { c.disconnect() }
    }

    /** Scarica l'APK e controlla dimensione e SHA-256; restituisce il file verificato. */
    fun download(u: Update, destDir: File, progress: (Long, Long) -> Unit = { _, _ -> }, cancelled: () -> Boolean = { false }): File {
        destDir.mkdirs()
        val dest = File(destDir, u.name); val part = File(destDir, u.name + ".part")
        val md = MessageDigest.getInstance("SHA-256")
        var got = 0L
        try {
            val c = open(u.url, 30000)
            try {
                part.outputStream().use { out ->
                    c.inputStream.use { ins ->
                        val buf = ByteArray(256 * 1024)
                        while (true) {
                            val n = ins.read(buf); if (n < 0) break
                            if (cancelled()) throw Cancelled()
                            got += n
                            if (got > u.size) throw UpdateError("Il file scaricato è più grande del previsto: non lo installo.")
                            out.write(buf, 0, n); md.update(buf, 0, n); progress(got, u.size)
                        }
                    }
                }
            } finally { c.disconnect() }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            if (got != u.size || !MessageDigest.isEqual(hex.toByteArray(), u.sha256.toByteArray()))
                throw UpdateError("Il file scaricato è incompleto o alterato: non lo installo.")
            dest.delete(); part.renameTo(dest)
            return dest
        } catch (e: IOException) {
            throw UpdateError("Non riesco a scaricare l'aggiornamento (${e.message}).", e)
        } finally { part.delete() }
    }
}
