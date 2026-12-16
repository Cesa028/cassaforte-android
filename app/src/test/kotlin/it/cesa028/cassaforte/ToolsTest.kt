package it.cesa028.cassaforte

import it.cesa028.cassaforte.data.Generator
import it.cesa028.cassaforte.net.Favicons
import it.cesa028.cassaforte.net.SiteUrl
import it.cesa028.cassaforte.net.Updater
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress

class ToolsTest {
    @Test fun generatorHonoursOptions() {
        repeat(50) {
            val p = Generator.generate(16, lower = true, upper = true, digits = true, symbols = true)
            assertEquals(16, p.length)
            assertTrue(p.any { it.isLowerCase() } && p.any { it.isUpperCase() } && p.any { it.isDigit() } && p.any { !it.isLetterOrDigit() })
            assertTrue(p.none { it in "O0oIl1|`'\"" })
        }
        assertTrue(Generator.generate(30, symbols = false, upper = false).all { it.isLowerCase() || it.isDigit() })
        assertEquals(4, Generator.generate(1).length)                       // almeno un carattere per gruppo
        assertNotEquals(Generator.generate(24), Generator.generate(24))
    }

    @Test fun strength() {
        assertEquals(-1, Generator.strength("").score)
        assertEquals(0, Generator.strength("password1").score)               // parola comune: tetto a 24 bit
        assertTrue(Generator.strength(Generator.generate(24)).score >= 3)
    }

    @Test fun safeUrlOnlyHttp() {
        assertEquals("https://example.com", SiteUrl.safe("example.com"))
        assertEquals("http://example.com/x", SiteUrl.safe(" http://example.com/x "))
        for (bad in listOf("file:///c:/x.exe", "javascript:alert(1)", "ms-msdt:/id", "mailto:a@b.it", "C:\\Windows\\x.exe", "", "https://", "http://a\\b"))
            assertNull(bad, SiteUrl.safe(bad))
        assertEquals("example.com", SiteUrl.hostKey("https://www.Example.com/login"))
        assertNull(SiteUrl.hostKey("file:///etc/passwd"))
    }

    private fun ip(s: String) = InetAddress.getByName(s)

    @Test fun onlyPublicAddresses() {
        for (a in listOf("127.0.0.1", "10.0.0.5", "192.168.1.1", "172.16.0.1", "169.254.1.1", "100.64.0.1", "0.0.0.0", "224.0.0.1", "::1", "fe80::1", "fc00::1", "fd12:3456::1", "::ffff:10.0.0.1", "2001:db8::1", "255.255.255.255"))
            assertFalse(a, Favicons.isGlobal(ip(a)))
        for (a in listOf("8.8.8.8", "1.1.1.1", "93.184.216.34", "2606:4700:4700::1111"))
            assertTrue(a, Favicons.isGlobal(ip(a)))
    }

    @Test fun httpsOnlyAndNoCustomPorts() {
        assertFalse(Favicons.okUrl("http://8.8.8.8/"))
        assertFalse(Favicons.okUrl("https://127.0.0.1/"))
        assertFalse(Favicons.okUrl("https://localhost/"))
        assertFalse(Favicons.okUrl("https://8.8.8.8:8443/"))
        assertFalse(Favicons.okUrl("ftp://8.8.8.8/"))
    }

    @Test fun findsIconsBestFirst() {
        val html = """<head><link rel="stylesheet" href="/s.css"><link rel='shortcut icon' href='/fav.ico'>
            <link rel="icon" sizes="32x32" href="/i32.png"><link rel="apple-touch-icon" sizes="180x180" href="/apple.png">
            <link rel="icon" href="/logo.svg"><link rel="icon" href="data:image/png;base64,AAA"></head>"""
        val urls = Favicons.findIconUrls(html, "https://example.com/")
        assertEquals(listOf("https://example.com/apple.png", "https://example.com/i32.png", "https://example.com/fav.ico"), urls)
    }

    private fun release(tag: String, name: String = "Cassaforte-1.2.0.apk", url: String = "https://github.com/Cesa028/cassaforte-android/releases/download/v1.2.0/Cassaforte-1.2.0.apk",
                        digest: String = "sha256:" + "a".repeat(64), size: Long = 1000, draft: Boolean = false, pre: Boolean = false) = JSONObject()
        .put("tag_name", tag).put("draft", draft).put("prerelease", pre).put("html_url", "https://github.com/x")
        .put("assets", JSONArray().put(JSONObject().put("name", name).put("browser_download_url", url).put("digest", digest).put("size", size)))

    @Test fun updaterAcceptsOnlyVerifiableNewerRelease() {
        val u = Updater.pickUpdate(release("v1.2.0"), "1.0.0")!!
        assertEquals("1.2.0", u.version); assertEquals("a".repeat(64), u.sha256)
        assertNull(Updater.pickUpdate(release("v1.2.0"), "1.2.0"))           // stessa versione
        assertNull(Updater.pickUpdate(release("v1.2.0"), "1.3.0"))           // mai un downgrade
        assertNull(Updater.pickUpdate(release("v1.2.0", draft = true), "1.0.0"))
        assertNull(Updater.pickUpdate(release("v1.2.0", pre = true), "1.0.0"))
        fun bad(r: JSONObject) = runCatching { Updater.pickUpdate(r, "1.0.0") }.exceptionOrNull() is Updater.UpdateError
        assertTrue(bad(release("v1.2.0", url = "https://evil.example/Cassaforte-1.2.0.apk")))
        assertTrue(bad(release("v1.2.0", url = "http://github.com/Cesa028/cassaforte-android/releases/download/v1.2.0/Cassaforte-1.2.0.apk")))
        assertTrue(bad(release("v1.2.0", digest = "")))
        assertTrue(bad(release("v1.2.0", digest = "sha256:zz")))
        assertTrue(bad(release("v1.2.0", size = 0)))
        assertTrue(bad(release("v1.2.0", size = Updater.MAX_SIZE + 1)))
        assertTrue(bad(release("v1.2.0", name = "Cassaforte-1.2.0.exe")))     // nessun APK con il nome atteso
        assertTrue(bad(release("latest")))
        assertTrue(Updater.hostOk("https://objects.githubusercontent.com/x"))
        assertFalse(Updater.hostOk("https://github.com.evil.example/x")); assertFalse(Updater.hostOk("http://github.com/x"))
    }
}
