package it.cesa028.cassaforte

import it.cesa028.cassaforte.crypto.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Carte (formato dell'app per Windows 1.6): salvataggio cifrato, campi sconosciuti, validazione. Solo dati finti. */
class CardTest {
    @get:Rule val tmp = TemporaryFolder()
    private val master = "Master-Finta-123"

    private fun sample() = Entry(kind = "card", title = "Visa finta", notes = "nota",
        card = Card(type = "credit", bank = "Banca Finta", number = "4111111111111111", holder = "Mario Rossi",
            expiry = "09/28", cvc = "987", key6 = "135791", pin = "86420"))

    @Test fun roundtripNoPlaintext() {
        val f = File(tmp.root, "c.vault")
        val v = Vault(f); v.create(master); v.add(sample())
        val raw = f.readText()
        for (s in listOf("4111", "Mario", "Banca Finta", "86420", "135791", "card")) assertFalse("in chiaro: $s", raw.contains(s))
        val w = Vault(f); w.unlock(master)
        val e = w.entries.single()
        assertTrue(e.isCard); assertTrue(sample().card!!.toJson().similar(e.card!!.toJson())); assertTrue(e.accounts.isEmpty())
        val o = e.toJson()
        assertEquals("card", o.getString("kind")); assertEquals(0, o.getJSONArray("accounts").length())
    }

    @Test fun unknownFieldsKept() {
        val o = JSONObject("""{"id":"x1","kind":"card","title":"t","fav":true,"accounts":[],"futuro":[1,2],
            "card":{"type":"bancomat","number":"12345678","pin":"1234","nuovo":{"a":"b"}}}""")
        val e = Entry.fromJson(o)
        assertTrue(e.isCard); assertEquals("Bancomat", e.card!!.typeLabel); assertEquals("5678", e.card!!.last4)
        val back = e.copy(title = "cambiato").toJson()
        assertEquals("[1,2]", back.getJSONArray("futuro").toString())
        assertEquals("b", back.getJSONObject("card").getJSONObject("nuovo").getString("a"))
        assertEquals("1234", back.getJSONObject("card").getString("pin"))
    }

    @Test fun kindDefaultsAndOddCard() {
        assertFalse(Entry.fromJson(JSONObject("""{"title":"vecchia"}""")).isCard)              // senza kind: password
        val odd = Entry.fromJson(JSONObject("""{"kind":"card","card":"strano"}"""))
        assertFalse(odd.isCard)
        assertEquals("strano", odd.toJson().getString("card"))                                 // conservato tale e quale
        assertEquals("login", Entry().toJson().getString("kind"))
    }

    @Test fun secretsNotInToString() {
        val s = sample().toString() + sample().card.toString()
        for (x in listOf("4111", "987", "86420", "135791", "Mario")) assertFalse(s.contains(x))
    }

    @Test fun validation() {
        assertNull(Card.validate("4111 1111 1111 1111", "09/28", "123", "1234"))
        assertNull(Card.validate("12345678", "", "", ""))
        assertEquals("number", Card.validate("1234567", "", "", "")!!.first)
        assertEquals("number", Card.validate("1".repeat(20), "", "", "")!!.first)
        assertEquals("expiry", Card.validate("12345678", "13/28", "", "")!!.first)
        assertEquals("expiry", Card.validate("12345678", "9/28", "", "")!!.first)
        assertEquals("cvc", Card.validate("12345678", "", "12", "")!!.first)
        assertEquals("cvc", Card.validate("12345678", "", "12a", "")!!.first)
        assertEquals("pin", Card.validate("12345678", "", "", "123")!!.first)
        assertEquals("pin", Card.validate("12345678", "", "", "123456789")!!.first)
        assertEquals("Carta di debito •••• 4321", Card.autoTitle("debit", "8765 4321"))
        assertEquals("4111 1111 1111 1111", Card.group("4111111111111111"))
        assertEquals("•••• •••• •••• 1111", Card.masked("4111111111111111"))
    }
}
