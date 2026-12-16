package it.cesa028.cassaforte

import it.cesa028.cassaforte.crypto.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VaultTest {
    @get:Rule val tmp = TemporaryFolder()
    private fun vault(name: String = "v.vault") = Vault(File(tmp.root, name))
    private val master = "Master-Finta-123"

    @Test fun roundtripAndWrongPassword() {
        val v = vault(); v.create(master)
        v.add(Entry(title = "Gmail", accounts = listOf(Account(username = "u", password = "s3cr€t è"))))
        val raw = v.file.readText()
        assertFalse(raw.contains("Gmail")); assertFalse(raw.contains("s3cr"))
        assertTrue(runCatching { vault().unlock("sbagliata") }.exceptionOrNull() is WrongPassword)
        val w = vault(); w.unlock(master)
        assertEquals("s3cr€t è", w.entries[0].accounts[0].password)
    }

    @Test fun tamperDetected() {
        val v = vault(); v.create(master); v.add(Entry(title = "x"))
        val d = JSONObject(v.file.readText()); val data = d.getString("data")
        d.put("data", data.dropLast(6) + "AAAAAA"); v.file.writeText(d.toString())
        val ex = runCatching { vault().unlock(master) }.exceptionOrNull()
        assertTrue(ex is CorruptVault)
    }

    @Test fun garbageAndFormats() {
        val f = File(tmp.root, "g.vault"); f.writeText("non json")
        assertTrue(runCatching { Vault(f).unlock("x") }.exceptionOrNull() is CorruptVault)
        f.writeText("""{"format":1}"""); assertTrue(runCatching { Vault(f).unlock("x") }.exceptionOrNull() is CorruptVault)
        f.writeText("""{"format":9}"""); assertTrue(runCatching { Vault(f).unlock("x") }.exceptionOrNull() is CorruptVault)
    }

    @Test fun scryptParametersAreBounded() {
        val v = vault(); v.create(master)
        for ((n, r, p) in listOf(Triple(1 shl 19, 8, 1), Triple(1 shl 13, 8, 1), Triple(65535, 8, 1), Triple(1 shl 16, 9, 1), Triple(1 shl 16, 8, 3), Triple(1 shl 16, 0, 1))) {
            val d = JSONObject(v.file.readText())
            d.getJSONObject("wraps").getJSONObject("master").getJSONObject("kdf").put("n", n).put("r", r).put("p", p)
            val f = File(tmp.root, "m.vault"); f.writeText(d.toString())
            assertTrue("n=$n r=$r p=$p", runCatching { Vault(f).unlock(master) }.exceptionOrNull() is CorruptVault)
        }
        val d = JSONObject(v.file.readText())
        d.getJSONObject("wraps").getJSONObject("master").getJSONObject("kdf").put("salt", "AAAA")   // salt troppo corto
        val f = File(tmp.root, "m2.vault"); f.writeText(d.toString())
        assertTrue(runCatching { Vault(f).unlock(master) }.exceptionOrNull() is CorruptVault)
        assertTrue(runCatching { VaultFormat.validateFile(f.readBytes()) }.exceptionOrNull() is CorruptVault)
    }

    @Test fun recoveryKeyResetAndRotation() {
        val v = vault(); v.create(master); v.add(Entry(title = "a"))
        val rk = v.recoveryKey!!
        assertTrue(Regex("^([A-Z2-7]{5}-){5}[A-Z2-7]{5}$").matches(rk))
        val old = v.file.readText()
        val w = vault()
        // minuscole, spazi e trattini diversi vengono normalizzati
        w.resetWithRecovery(" " + rk.lowercase().replace("-", " ") + " ", "Nuova-Master-9")
        assertEquals("a", w.entries[0].title)
        assertTrue(runCatching { vault().unlock(master) }.exceptionOrNull() is WrongPassword)
        vault().unlock("Nuova-Master-9")
        // la vecchia copia del file con la vecchia master non apre i dati correnti (DK ruotata)
        File(tmp.root, "old.vault").writeText(old)
        assertNotEquals(old, v.file.readText())
        assertFalse(w.backupFile.exists())
        assertTrue(runCatching { vault().resetWithRecovery("AAAAA-AAAAA-AAAAA-AAAAA-AAAAA-AAAAA", "x1234567") }.exceptionOrNull() is WrongRecoveryKey)
        assertTrue(runCatching { vault().resetWithRecovery("corta", "x1234567") }.exceptionOrNull() is WrongRecoveryKey)
    }

    @Test fun changeMasterAndNewRecoveryKey() {
        val v = vault(); v.create(master); v.add(Entry(title = "a"))
        val rk1 = v.recoveryKey!!
        v.changeMaster("Altra-Master-77")
        assertTrue(v.verify("Altra-Master-77")); assertFalse(v.verify(master))
        val rk2 = v.newRecoveryKey()
        assertNotEquals(rk1, rk2)
        assertTrue(runCatching { vault().resetWithRecovery(rk1, "zzzzzzzz1") }.exceptionOrNull() is WrongRecoveryKey)
        val w = vault(); w.unlock("Altra-Master-77"); assertEquals(rk2, w.recoveryKey)
    }

    @Test fun unknownFieldsArePreserved() {
        val v = vault(); v.create(master)
        v.add(Entry(title = "t", extra = JSONObject().put("futuro", "valore"), accounts = listOf(Account(username = "u", extra = JSONObject().put("x", 5)))))
        val w = vault(); w.unlock(master); w.save()
        val z = vault(); z.unlock(master)
        assertEquals("valore", z.entries[0].extra.getString("futuro"))
        assertEquals(5, z.entries[0].accounts[0].extra.getInt("x"))
    }

    @Test fun backupKeptOnSave() {
        val v = vault(); v.create(master)
        assertFalse(v.backupFile.exists())
        v.add(Entry(title = "a")); assertTrue(v.backupFile.exists())
    }

    @Test fun lockWipes() {
        val v = vault(); v.create(master); v.add(Entry(title = "a")); v.lock()
        assertFalse(v.unlocked); assertTrue(v.entries.isEmpty()); assertNull(v.recoveryKey)
    }
}
