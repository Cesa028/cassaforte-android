package it.cesa028.cassaforte

import it.cesa028.cassaforte.crypto.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Compatibilità con l'app per Windows. Due livelli:
 *  1) un archivio d'esempio creato dal desktop (committato, dati finti) si apre qui;
 *  2) se il sorgente del desktop è presente, si lancia il VERO vault.py (cartelle temporanee, mai l'archivio dell'utente)
 *     in entrambe le direzioni.
 */
class DesktopCompatTest {
    @get:Rule val tmp = TemporaryFolder()
    private val master = "Master-Finta-123"

    private fun res(n: String) = javaClass.classLoader!!.getResourceAsStream(n)!!.readBytes()

    @Test fun opensArchiveCreatedByDesktop() {
        val f = tmp.newFile("d.vault"); f.writeBytes(res("desktop-sample.vault"))
        val expected = JSONObject(String(res("desktop-sample.json"), Charsets.UTF_8))
        VaultFormat.validateFile(f.readBytes())
        val v = Vault(f); v.unlock(master)
        assertEquals(expected.getString("recovery_key"), v.recoveryKey)
        assertEquals(expected.getJSONArray("entries").length(), v.entries.size)
        val banca = v.entries.first { it.title == "Esempio Banca" }
        assertEquals(2, banca.accounts.size); assertTrue(banca.fav); assertEquals("Banca", banca.category)
        assertEquals("Note con àccènti e 日本語 €", banca.notes)
        assertEquals(listOf(RecoveryCode("1111-2222", false), RecoveryCode("3333-4444", true)), banca.accounts[0].codes)
        assertEquals("Altra/Pass\"1", banca.accounts[1].password)
        assertEquals("pw-singola", v.entries.first { it.title == "Sito singolo" }.accounts[0].password)
        assertTrue(v.icons.has("banca.example"))
        assertFalse(banca.isCard)
        val carta = v.entries.single { it.isCard }
        assertCampioneCarta(carta)
        // riscrittura da Android: la voce resta identica a quella del desktop, campi sconosciuti compresi
        val src = expected.getJSONArray("entries")
        for (i in 0 until src.length()) assertTrue("voce $i", src.getJSONObject(i).similar(v.entries[i].toJson()))
        v.save()
        val again = Vault(f); again.unlock(master)
        assertTrue(src.getJSONObject(2).similar(again.entries[2].toJson()))
        assertFalse(runCatching { Vault(f).unlock("sbagliata") }.isSuccess)
        // la chiave di recupero creata dal desktop apre l'archivio anche qui
        val w = Vault(f); w.resetWithRecovery(expected.getString("recovery_key").lowercase(), "Nuova-Master-1")
        assertEquals(3, w.entries.size)
    }

    private fun assertCampioneCarta(e: Entry) {
        val c = e.card!!
        assertEquals("debit", c.type); assertEquals("Banca Finta", c.bank); assertEquals("4111111111111111", c.number)
        assertEquals("Mario Rossi", c.holder); assertEquals("09/28", c.expiry); assertEquals("123", c.cvc)
        assertEquals("654321", c.key6); assertEquals("24680", c.pin); assertEquals("1111", c.last4)
        assertTrue(e.fav); assertTrue(e.accounts.isEmpty())
        assertEquals("da conservare", c.extra.getString("futuro_carta"))
        assertEquals(1, e.extra.getJSONObject("futuro_voce").getInt("x"))
    }

    private fun desktopDir(): File? {
        val d = File(System.getenv("CASSAFORTE_DESKTOP") ?: "C:/progetti/Cassaforte")
        return d.takeIf { File(it, "vault.py").isFile }
    }

    private fun python(vararg args: String): String {
        val helper = File("src/test/python/desktop_helper.py").absoluteFile
        val p = ProcessBuilder(listOf("python", helper.path) + args).redirectErrorStream(false).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        val err = p.errorStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(p.waitFor(60, TimeUnit.SECONDS)); assertEquals("python: $err", 0, p.exitValue())
        return out
    }

    private fun pythonAvailable(): Boolean = runCatching {
        val p = ProcessBuilder("python", "-c", "import cryptography").start(); p.waitFor(20, TimeUnit.SECONDS) && p.exitValue() == 0
    }.getOrDefault(false)

    @Test fun liveDesktopCreatesAndAndroidOpens() {
        val dir = desktopDir(); assumeTrue("sorgente desktop non presente", dir != null); assumeTrue(pythonAvailable())
        val f = File(tmp.root, "live.vault")
        val dump = JSONObject(python("make", dir!!.path, f.path, master))
        val v = Vault(f); v.unlock(master)
        assertEquals(dump.getString("recovery_key"), v.recoveryKey)
        val entries = dump.getJSONArray("entries")
        assertEquals(entries.length(), v.entries.size)
        for (i in 0 until entries.length()) assertTrue("voce $i", entries.getJSONObject(i).similar(v.entries[i].toJson()))
        assertEquals(dump.getJSONObject("icons").getJSONObject("banca.example").getString("png"),
            v.icons.getJSONObject("banca.example").getString("png"))
        assertCampioneCarta(v.entries.single { it.isCard })
        // Android modifica la carta, il vero vault.py la rilegge con i campi sconosciuti intatti
        val c = v.entries.single { it.isCard }
        v.update(c.copy(title = "Modificata su Android", card = c.card!!.copy(pin = "1357")))
        val back = JSONObject(python("check", dir.path, f.path, master)).getJSONArray("entries")
        val bc = (0 until back.length()).map { back.getJSONObject(it) }.single { it.optString("kind") == "card" }
        assertEquals("Modificata su Android", bc.getString("title"))
        assertEquals("1357", bc.getJSONObject("card").getString("pin"))
        assertEquals("da conservare", bc.getJSONObject("card").getString("futuro_carta"))
        assertEquals(1, bc.getJSONObject("futuro_voce").getInt("x"))
    }

    @Test fun androidCreatesAndLiveDesktopOpens() {
        val dir = desktopDir(); assumeTrue("sorgente desktop non presente", dir != null); assumeTrue(pythonAvailable())
        val f = File(tmp.root, "android.vault")
        val pw = "Pässwörd-日本-€-42"                       // non ASCII: passa da file UTF-8
        val pwFile = tmp.newFile("pw.txt"); pwFile.writeText(pw, Charsets.UTF_8)
        val v = Vault(f); v.create(pw)
        v.add(Entry(title = "Da Android", url = "https://a.example", category = "Web", fav = true, notes = "ñ è €",
            accounts = listOf(Account(label = "uno", username = "u1", password = "p1\"\\/", codes = listOf(RecoveryCode("AAAA", true), RecoveryCode("BBBB", false))),
                Account(username = "u2", password = "p2"))))
        v.add(Entry(kind = "card", title = Card.autoTitle("bancomat", "5555444433332222"),
            card = Card(type = "bancomat", number = "5555444433332222", holder = "Anna Bianchi", expiry = "12/30", pin = "9753")))
        v.putIcon("a.example", byteArrayOf(1, 2, 3))
        v.save()
        val dump = JSONObject(python("check", dir!!.path, f.path, "@" + pwFile.path))
        assertEquals(v.recoveryKey, dump.getString("recovery_key"))
        val e = dump.getJSONArray("entries").getJSONObject(0)
        assertEquals("Da Android", e.getString("title")); assertTrue(e.getBoolean("fav"))
        assertEquals("ñ è €", e.getString("notes"))
        val a = e.getJSONArray("accounts").getJSONObject(0)
        assertEquals("p1\"\\/", a.getString("password"))
        assertTrue(a.getJSONArray("codes").getJSONObject(0).getBoolean("used"))
        assertEquals(2, e.getJSONArray("accounts").length())
        assertTrue(dump.getJSONObject("icons").has("a.example"))
        val dc = dump.getJSONArray("entries").getJSONObject(1)
        assertEquals("card", dc.getString("kind")); assertEquals("Bancomat •••• 2222", dc.getString("title"))
        assertEquals("9753", dc.getJSONObject("card").getString("pin")); assertEquals(0, dc.getJSONArray("accounts").length())
        // recupero con la chiave di recupero, fatto dal vero vault.py
        val rkFile = tmp.newFile("rk.txt"); rkFile.writeText(v.recoveryKey!!)
        val nm = tmp.newFile("nm.txt"); nm.writeText("Nuova-Master-55")
        val after = JSONObject(python("checkrk", dir.path, f.path, "@" + rkFile.path, "@" + nm.path))
        assertEquals("Da Android", after.getJSONArray("entries").getJSONObject(0).getString("title"))
        val back = Vault(f); back.unlock("Nuova-Master-55")           // il file riscritto dal desktop si riapre su Android
        assertEquals("p2", back.entries[0].accounts[1].password)
    }
}
