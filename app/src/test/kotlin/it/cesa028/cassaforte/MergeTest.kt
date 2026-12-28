package it.cesa028.cassaforte

import it.cesa028.cassaforte.crypto.*
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.random.Random

/** Gli stessi casi di tests/test_merge.py dell'app per Windows. */
class MergeTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun site(user: String = "io", pw: String = "p", t: Double = 100.0, url: String = "https://sito.it", title: String = "Sito", notes: String = "",
                     accounts: List<Account> = listOf(Account(username = user, password = pw))) =
        Entry(title = title, url = url, notes = notes, created = t, modified = t, accounts = accounts)
    private fun logins(l: List<Entry>) = l.flatMap { e -> e.accounts.map { it.username to it.password } }
    private fun merge(a: List<Entry>, b: List<Entry>) = Merge.entries(a, b)

    @Test fun newerPasswordWinsBothWays() {
        val old = site(pw = "vecchia"); val new = site("IO ", "nuova", 200.0, "www.sito.it/login")
        val (out, r) = merge(listOf(old), listOf(new))
        assertEquals(Merged(0, 1), r); assertEquals("nuova", out.single().accounts.single().password)
        assertEquals(Merged(0, 0), merge(listOf(new), listOf(old)).second); assertEquals("vecchia", old.accounts[0].password)
        assertEquals(Merged(0, 0), merge(out, listOf(new)).second)
    }

    @Test fun onlyNewThingsAreAdded() {
        val (out, r) = merge(listOf(site(), site(title = "Mio", url = "https://mio.it")), listOf(site("altro", "x"), site(title = "Nuovo", url = "https://nuovo.it")))
        assertEquals(Merged(2, 0), r); assertEquals(listOf("Sito", "Mio", "Nuovo"), out.map { it.title })
    }

    @Test fun doubtsNeverLoseAPassword() {
        val two = site(accounts = listOf(Account(username = "io", password = "1"), Account(username = "io", password = "2")))
        assertEquals(setOf("1", "2", "3"), logins(merge(listOf(two), listOf(site(pw = "3", t = 999.0))).first).map { it.second }.toSet())
        assertEquals(setOf("1", "2"), logins(merge(listOf(site(pw = "0", t = 1.0)), listOf(site(pw = "1", t = 5.0), site(pw = "2", t = 9.0))).first).map { it.second }.toSet())
        assertEquals(listOf("io" to "c'è"), logins(merge(listOf(site(pw = "c'è", t = 1.0)), listOf(site(pw = "", t = 9.0))).first))
    }

    @Test fun starDoesNotMakeAnOldPasswordWin() {
        val v = Vault(File(tmp.root, "a")); v.create("Master-Finta-123"); v.add(site(pw = "vecchia"))
        v.update(v.entries[0].copy(fav = true))
        val (out, r) = merge(v.entries, listOf(site(pw = "nuova", t = 200.0)))
        assertEquals(Merged(0, 1), r); assertEquals("nuova", out[0].accounts[0].password); assertTrue(out[0].fav)
        v.update(v.entries[0].copy(accounts = v.entries[0].accounts.map { it.copy(password = "cambiata ora") }))
        assertEquals(Merged(0, 0), merge(v.entries, listOf(site(pw = "nuova", t = 200.0))).second)
    }

    @Test fun cardsMatchByNumber() {
        fun card(n: String, pin: String, t: Double) = Entry(title = "Carta", kind = "card", created = t, card = Card(number = n, pin = pin))
        val (out, r) = merge(listOf(card("4111 1111", "1", 100.0)), listOf(card("41111111", "2", 200.0), card("5555", "3", 50.0)))
        assertEquals(Merged(1, 1), r); assertEquals(listOf("2", "3"), out.map { it.card!!.pin })
    }

    @Test fun anotherMasterIsAsked() {
        val old = File(tmp.root, "old")
        val a = Vault(File(tmp.root, "a")); a.create("Master-Finta-123"); a.add(site(pw = "vecchia"))
        val b = Vault(File(tmp.root, "b")); b.create("Altra-Master-9"); b.add(site(pw = "nuova", t = 200.0)); b.add(site(title = "Due", url = "due.it"))
        b.putIcon("due.it", byteArrayOf(1)); b.save()
        val before = a.fileBytes()
        assertNull(a.mergeWith(b.fileBytes(), old))
        assertThrows(WrongPassword::class.java) { a.mergeWith(b.fileBytes(), old, "sbagliata") }
        assertArrayEquals(before, a.fileBytes()); assertFalse(old.exists())
        assertEquals(Merged(1, 1), a.mergeWith(b.fileBytes(), old, "Altra-Master-9")); assertArrayEquals(before, old.readBytes())
        a.lock(); a.unlock("Master-Finta-123")
        assertEquals(listOf("nuova", "p"), logins(a.entries).map { it.second }); assertTrue(a.icons.has("due.it"))
        a.lock(); assertThrows(VaultException::class.java) { a.mergeWith(b.fileBytes(), old) }
    }

    /** Centinaia di archivi casuali: merge.py e Merge.kt devono dare lo stesso identico risultato. */
    @Test fun sameResultAsDesktop() {
        val dir = File(System.getenv("CASSAFORTE_DESKTOP") ?: "C:/progetti/Cassaforte")
        assumeTrue("sorgente desktop non presente", File(dir, "merge.py").isFile)
        val exe = System.getenv("CASSAFORTE_PYTHON") ?: "python"
        assumeTrue(runCatching { ProcessBuilder(exe, "--version").start().waitFor() == 0 }.getOrDefault(false))
        val rnd = Random(7)
        fun account() = Account(id = "a${rnd.nextInt(8)}", label = listOf("", "L").random(rnd), username = listOf("", "io", "IO", "tu").random(rnd), password = listOf("", "1", "2", "3").random(rnd),
            codes = List(rnd.nextInt(3)) { RecoveryCode("c$it", rnd.nextBoolean()) }).let { if (rnd.nextBoolean()) Merge.stamp(it, rnd.nextInt(9).toDouble()) else it }
        fun entry() = if (rnd.nextInt(5) == 0) Entry(id = "e${rnd.nextInt(6)}", title = "Carta", kind = "card", modified = rnd.nextInt(9).toDouble(), created = 0.0, card = Card(number = listOf("", "11", "1 1", "22").random(rnd), pin = "${rnd.nextInt(3)}"))
            else Entry(id = "e${rnd.nextInt(6)}", title = listOf("", "Uno", "uno ", "Due").random(rnd), url = listOf("", "uno.it", "https://www.uno.it/x", "due.it", "file:///x").random(rnd),
                notes = listOf("", "n", "m").random(rnd), category = listOf("", "Web").random(rnd), modified = rnd.nextInt(9).toDouble(), created = 0.0, accounts = List(rnd.nextInt(3)) { account() }.distinctBy { it.id })
        fun json(l: List<Entry>) = JSONArray().apply { l.forEach { put(it.toJson()) } }
        val cases = List(600) { List(2) { List(rnd.nextInt(5)) { entry() }.distinctBy { it.id } } }
        val input = File(tmp.root, "in.json").apply { writeText(JSONArray().apply { cases.forEach { put(JSONArray().put(json(it[0])).put(json(it[1]))) } }.toString()) }
        val output = File(tmp.root, "out.json")
        val p = ProcessBuilder(exe, File("src/test/python/merge_helper.py").absolutePath, dir.path, input.path, output.path).redirectErrorStream(true).start()
        val log = p.inputStream.bufferedReader().readText()
        assertEquals(log, 0, p.waitFor())
        val theirs = JSONArray(output.readText())
        // gli id creati al momento sono casuali: si confronta tutto il resto
        fun plain(l: List<Entry>) = l.map { e -> listOf(e.kind, e.title, e.url, e.notes, e.category, e.modified, e.card?.toJson()?.toString(),
            e.accounts.map { listOf(it.label, it.username, it.password, it.codes, it.extra.optDouble("changed", -1.0)) }) }
        cases.forEachIndexed { i, (a, b) ->
            val (out, r) = merge(a, b); val o = theirs.getJSONArray(i)
            assertEquals("caso $i", o.getInt(1) to o.getInt(2), r.added to r.updated)
            val arr = o.getJSONArray(0)
            assertEquals("caso $i", plain(List(arr.length()) { Entry.fromJson(arr.getJSONObject(it)) }), plain(out))
        }
    }
}
