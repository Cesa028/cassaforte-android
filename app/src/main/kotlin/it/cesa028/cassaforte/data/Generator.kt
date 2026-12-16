package it.cesa028.cassaforte.data

import java.security.SecureRandom
import kotlin.math.ln
import kotlin.math.min

/** Generatore di password e stima della robustezza (stesse regole del PC). */
object Generator {
    const val SYMBOLS = "!@#$%^&*()-_=+[]{};:,.?/"
    private const val AMBIGUOUS = "O0oIl1|`'\""
    private val COMMON = listOf("password", "123456", "qwerty", "admin", "letmein", "iloveyou", "abc123", "welcome", "ciao", "juventus", "milan", "inter")
    val LABELS = listOf("Molto debole", "Debole", "Discreta", "Buona", "Eccellente")
    private val rng = SecureRandom()

    fun generate(length: Int = 20, lower: Boolean = true, upper: Boolean = true, digits: Boolean = true,
                 symbols: Boolean = true, avoidAmbiguous: Boolean = true): String {
        var sets = buildList {
            if (lower) add("abcdefghijklmnopqrstuvwxyz")
            if (upper) add("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
            if (digits) add("0123456789")
            if (symbols) add(SYMBOLS)
        }.ifEmpty { listOf("abcdefghijklmnopqrstuvwxyz") }
        if (avoidAmbiguous) sets = sets.map { s -> s.filter { it !in AMBIGUOUS } }
        val len = maxOf(length, sets.size)
        val pool = sets.joinToString("")
        val chars = ArrayList<Char>()
        sets.forEach { chars.add(it[rng.nextInt(it.length)]) }          // almeno un carattere per gruppo
        while (chars.size < len) chars.add(pool[rng.nextInt(pool.length)])
        for (i in chars.indices.reversed()) { val j = rng.nextInt(i + 1); val t = chars[i]; chars[i] = chars[j]; chars[j] = t }
        return chars.joinToString("")
    }

    data class Strength(val score: Int, val bits: Double, val label: String)

    /** Punteggio -1..4, bit di entropia stimati, etichetta. */
    fun strength(pw: String): Strength {
        if (pw.isEmpty()) return Strength(-1, 0.0, "")
        var pool = 0
        if (pw.any { it.isLowerCase() }) pool += 26
        if (pw.any { it.isUpperCase() }) pool += 26
        if (pw.any { it.isDigit() }) pool += 10
        if (pw.any { !it.isLetterOrDigit() }) pool += 32
        var bits = pw.length * (ln(maxOf(pool, 2).toDouble()) / ln(2.0))
        bits *= min(1.0, pw.toSet().size.toDouble() / pw.length * 1.6)
        val low = pw.lowercase()
        if (COMMON.any { it in low }) bits = min(bits, 24.0)
        val score = if (bits < 28) 0 else if (bits < 40) 1 else if (bits < 60) 2 else if (bits < 80) 3 else 4
        return Strength(score, bits, LABELS[score])
    }
}
