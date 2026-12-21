package it.cesa028.cassaforte

import it.cesa028.cassaforte.crypto.*
import it.cesa028.cassaforte.net.Favicons
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference

/** Controlli aggiunti con la revisione di sicurezza (vedi SECURITY.md). */
class SecurityTest {
    @get:Rule val tmp = TemporaryFolder()
    private val master = "Master-Finta-123"

    @Test fun accountToStringHidesSecrets() {
        val a = Account(username = "mario", password = "segretissima")
        val s = a.toString() + Entry(title = "x", accounts = listOf(a)).toString()
        assertFalse(s.contains("segretissima"))
    }

    @Test fun saveAfterLockNeverWritesAnUnreadableVault() {
        val f = File(tmp.root, "v.vault")
        val v = Vault(f); v.create(master); v.add(Entry(title = "Gmail"))
        val before = f.readBytes()
        v.lock()
        assertTrue(runCatching { v.save() }.exceptionOrNull() is VaultException)
        assertArrayEquals(before, f.readBytes())
        Vault(f).also { it.unlock(master); assertEquals("Gmail", it.entries[0].title) }
    }

    @Test fun lockRacingWithSavesLeavesAValidVault() {
        val f = File(tmp.root, "r.vault")
        val v = Vault(f); v.create(master)
        repeat(20) { round ->
            v.unlock(master)
            val start = CountDownLatch(1); val err = AtomicReference<Throwable?>()
            val writer = Thread {
                start.await()
                repeat(5) { i -> runCatching { v.add(Entry(title = "r$round-$i")) }.exceptionOrNull()?.let { if (it !is VaultException) err.set(it) } }
            }
            writer.start(); start.countDown(); v.lock(); writer.join()
            assertNull(err.get())
            Vault(f).unlock(master)        // dopo ogni corsa l'archivio si apre ancora con la master
        }
    }

    @Test fun nat64And6to4AreNotPublic() {
        assertFalse(Favicons.isGlobal(InetAddress.getByName("64:ff9b::7f00:1")))
        assertFalse(Favicons.isGlobal(InetAddress.getByName("2002:7f00:1::1")))
        assertTrue(Favicons.isGlobal(InetAddress.getByName("2a00:1450:4002:400::200e")))
    }

    @Test fun hugeImagesAreDownsampledWhileDecoding() {
        assertEquals(1, Favicons.sampleSize(64, 64))
        assertTrue(256 / Favicons.sampleSize(256, 256) >= 128)
        assertTrue(4096 / Favicons.sampleSize(4096, 4096) in 128..255)
        assertTrue(4096 / Favicons.sampleSize(4096, 16) >= 128)
    }
}
