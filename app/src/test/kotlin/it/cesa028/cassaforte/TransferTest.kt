package it.cesa028.cassaforte

import it.cesa028.cassaforte.crypto.*
import it.cesa028.cassaforte.net.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class TransferTest {
    @get:Rule val tmp = TemporaryFolder()
    private val master = "Master-Finta-123"

    private class Side(name: String, data: ByteArray = ByteArray(0), canSend: Boolean = true, apply: ((ByteArray) -> Any?)? = null) : TransferEvents {
        val q = LinkedBlockingQueue<Pair<String, Any>>()
        @Volatile var got: ByteArray? = null
        val t = Transfer(name, canSend, { data }, apply ?: { got = it; true }, this)
        override fun onCode(s: Session) { q += "code" to s }
        override fun onWorking(s: Session) = Unit
        override fun onProgress(fraction: Float) = Unit
        override fun onDone(s: Session, result: Any?) { q += "done" to (result ?: Unit) }
        override fun onFailed(text: String) { q += "failed" to text }
        fun next(kind: String): Any { val e = q.poll(20, TimeUnit.SECONDS); assertEquals("$e", kind, e?.first); return e!!.second }
    }

    private fun link(a: Side, port: Int, action: Action): Session {
        assertTrue(a.t.connect(listOf(LanAddress("127.0.0.1", port)), "PC", action))
        return a.next("code") as Session
    }

    /** Gli stessi valori di tests/test_transfer.py del desktop: se cambiano, le due app non si parlano più. */
    @Test fun vectors() {
        val t = Protocol.transcript("uno".toByteArray(), "due".toByteArray(), "tre".toByteArray())
        val (a, b) = Protocol.sessionKeys(ByteArray(48) { it.toByte() }, t)
        assertEquals("b2b6df325e18fcb823634dd36a41cea6971e0eb0dc9d5b5a423f274380811239", Protocol.hex(Protocol.commitment("chiave".toByteArray(), ByteArray(32) { 'n'.code.toByte() })))
        assertEquals("393843", Protocol.shortCode(t))
        assertEquals("861159892d76e40a8a74fbd6d604ef77e32c2be0990868266a74a1747b826279", Protocol.hex(a))
        assertEquals("ab705ea7586a9c56539ac1484d25850978922cb3a1eb38551a5a3ac1fa92dc31", Protocol.hex(b))
    }

    @Test fun phoneToPhoneBothWays() {
        val data = VaultFormat.randomBytes(700_000)
        for (action in Action.entries) {
            val a = Side("A", data); val b = Side("B", data)
            try {
                val sa = link(a, b.t.port, action); val sb = b.next("code") as Session
                assertEquals(sa.code, sb.code); assertEquals("B" to "A", sa.peer to sb.peer)
                sa.confirm()
                assertNull("con una sola conferma non parte nulla", a.q.poll(700, TimeUnit.MILLISECONDS))
                sb.confirm(); a.next("done"); b.next("done")
                assertArrayEquals(data, if (action == Action.SEND) b.got else a.got)
            } finally { a.t.close(); b.t.close() }
        }
    }

    @Test fun refusalsErrorsAndCancel() {
        val a = Side("A", byteArrayOf(1)); val b = Side("B", canSend = false) { throw CorruptVault() }; val c = Side("C")
        try {
            a.t.connect(listOf(LanAddress("127.0.0.1", b.t.port)), "B", Action.RECEIVE)
            assertTrue((a.next("failed") as String).contains("archivio da inviare"))
            link(a, b.t.port, Action.SEND); b.next("code")
            c.t.connect(listOf(LanAddress("127.0.0.1", b.t.port)), "B", Action.SEND)
            assertTrue((c.next("failed") as String).contains("già facendo"))
            a.t.cancel()
            assertTrue((b.next("failed") as String).contains("annullato"))
            val s = link(a, b.t.port, Action.SEND); s.confirm(); (b.next("code") as Session).confirm()
            assertTrue((a.next("failed") as String).contains("rimasto com'era"))
            assertTrue((b.next("failed") as String).contains("illeggibile"))
        } finally { a.t.close(); b.t.close(); c.t.close() }
    }

    @Test fun addressesAndNames() {
        assertEquals(LanAddress("192.168.1.20", Protocol.PORT), Protocol.parseAddress(" 192.168.1.20 "))
        assertEquals(LanAddress("10.0.0.5", 47821), Protocol.parseAddress("10.0.0.5:47821"))
        for (bad in listOf("8.8.8.8", "100.64.0.1", "192.168.1", "192.168.1.2:", "192.168.1.2:99999", "ciao", "", "169.254.1.1")) assertNull(bad, Protocol.parseAddress(bad))
        assertEquals("Pixel<b>", Protocol.cleanName("Pixel\n<b>\u202e")); assertEquals("Dispositivo", Protocol.cleanName("\u0000"))
    }

    @Test fun replacingTheArchive() {
        val old = File(tmp.root, "old")
        val a = Vault(File(tmp.root, "a")); a.create(master); a.add(Entry(title = "Uno"))
        val b = Vault(File(tmp.root, "b"))
        assertFalse(b.replaceWith(a.fileBytes(), old)); assertFalse(old.exists())
        b.unlock(master); b.add(Entry(title = "Due"))
        assertTrue("stessa master: resta aperto", a.replaceWith(b.fileBytes(), old)); assertTrue(old.isFile)
        a.add(Entry(title = "Tre")); a.lock(); a.unlock(master)
        assertEquals(listOf("Uno", "Due", "Tre"), a.entries.map { it.title })
        b.newRecoveryKey()                                              // chiave dati nuova, stessa master
        assertTrue(a.replaceWith(b.fileBytes(), old)); assertEquals(b.recoveryKey, a.recoveryKey)
        val before = a.fileBytes()
        for (bad in listOf("", "{}", "{\"format\": 2}")) assertThrows(CorruptVault::class.java) { a.replaceWith(bad.toByteArray(), old) }
        assertArrayEquals(before, a.fileBytes()); assertTrue(a.unlocked)
        b.changeMaster("Nuova-Master-55")
        assertFalse("master cambiata: va scritta", a.replaceWith(b.fileBytes(), old)); assertFalse(a.unlocked)
        a.unlock("Nuova-Master-55")
    }

    /** Il vero transfer.py del desktop e questo codice, in tutte e due le direzioni. */
    @Test fun liveWithDesktop() {
        val dir = File(System.getenv("CASSAFORTE_DESKTOP") ?: "C:/progetti/Cassaforte")
        assumeTrue("sorgente desktop non presente", File(dir, "transfer.py").isFile)
        val exe = System.getenv("CASSAFORTE_PYTHON") ?: "python"
        assumeTrue(runCatching { ProcessBuilder(exe, "-c", "import cryptography").start().waitFor() == 0 }.getOrDefault(false))
        val p = ProcessBuilder(exe, File("src/test/python/transfer_helper.py").absolutePath, dir.path, File(tmp.root, "pc.vault").path, master)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val v = Vault(File(tmp.root, "phone.vault"))
        var side: Side? = null
        try {
            val out = p.inputStream.bufferedReader()
            val port = out.readLine().removePrefix("port ").toInt()
            // 1) telefono nuovo: riceve dal PC
            var a = Side("Telefono", canSend = false) { v.replaceWith(it, File(tmp.root, "r")) }.also { side = it }
            var s = link(a, port, Action.RECEIVE)
            assertEquals("code ${s.code}", out.readLine()); assertEquals("PC di prova", s.peer)
            s.confirm(); assertEquals(false, a.next("done")); assertTrue(out.readLine().startsWith("done"))
            a.t.close()
            v.unlock(master); assertEquals(listOf("Dal PC"), v.entries.map { it.title })
            // 2) aggiunge una voce e la rimanda: il PC resta aperto con le voci nuove
            v.add(Entry(title = "Dal telefono", accounts = listOf(Account(username = "è", password = "€"))))
            a = Side("Telefono", v.fileBytes()).also { side = it }
            s = link(a, port, Action.SEND)
            assertEquals("code ${s.code}", out.readLine())
            s.confirm(); a.next("done")
            assertEquals("done True Dal PC|Dal telefono", out.readLine())
            a.t.close()
            // 3) unione: la password cambiata qui dopo resta, la voce che manca torna
            v.remove(v.entries[1].id)
            v.update(v.entries[0].let { e -> e.copy(accounts = e.accounts.map { it.copy(password = "nuova") }) })
            a = Side("Telefono") { v.mergeWith(it, File(tmp.root, "r")) }.also { side = it }
            s = link(a, port, Action.RECEIVE)
            assertEquals("code ${s.code}", out.readLine())
            s.confirm(); assertEquals(Merged(1, 0), a.next("done"))
            assertEquals(listOf("nuova", "€"), v.entries.map { it.accounts[0].password })
        } finally { side?.t?.close(); p.destroy() }
    }
}
