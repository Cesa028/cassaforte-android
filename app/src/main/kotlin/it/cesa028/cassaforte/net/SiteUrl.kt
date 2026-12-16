package it.cesa028.cassaforte.net

import java.net.URI

object SiteUrl {
    /** Solo http/https: un indirizzo come file:///x o javascript: non deve mai essere aperto dal sistema. */
    fun safe(url: String?): String? {
        var u = (url ?: "").filter { it >= ' ' }.trim()
        if (u.isEmpty()) return null
        if (!u.contains("://")) {
            if (Regex("^[a-z][a-z0-9+.-]*:(?!\\d)", RegexOption.IGNORE_CASE).containsMatchIn(u)) return null
            u = "https://$u"
        }
        return try {
            if ('\\' in u) return null
            val p = URI(u)
            if (p.scheme?.lowercase() !in setOf("http", "https") || p.host.isNullOrEmpty()) return null
            u
        } catch (e: Exception) {
            null
        }
    }

    /** Dominio usato come chiave (minuscolo, senza «www.»); null se non è un sito web valido. */
    fun hostKey(url: String?): String? {
        val u = safe(url) ?: return null
        val h = runCatching { URI(u).host }.getOrNull()?.lowercase() ?: return null
        return if (h.startsWith("www.")) h.substring(4) else h
    }
}
