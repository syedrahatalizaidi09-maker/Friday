package com.friday.tutor.data

/**
 * Turns Hindi (Devanagari) script into Roman Urdu, e.g. "आप कैसे हैं" → "aap kaise hain".
 * Gemini often writes spoken Urdu in Hindi letters; the user wants Roman Urdu / English only.
 */
object Translit {
    private val cons = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n", 'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n", 'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m", 'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "w",
        'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
        '\u0958' to "q", '\u0959' to "kh", '\u095A' to "gh", '\u095B' to "z", '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f", '\u095F' to "y",
    )
    private val nuktaBase = mapOf('क' to '\u0958', 'ख' to '\u0959', 'ग' to '\u095A', 'ज' to '\u095B', 'ड' to '\u095C', 'ढ' to '\u095D', 'फ' to '\u095E', 'य' to '\u095F')
    private val vowels = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo", 'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai",
        'ओ' to "o", 'औ' to "au", 'ऍ' to "e", 'ऑ' to "o",
    )
    private val matras = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "oo", 'ृ' to "ri", 'े' to "e", 'ै' to "ai",
        'ो' to "o", 'ौ' to "au", 'ॅ' to "e", 'ॉ' to "o",
    )
    private const val VIRAMA = '्'; private const val NUKTA = '़'
    private val digits = "०१२३४५६७८९"

    fun hasDevanagari(s: String) = s.any { it in '\u0900'..'\u097F' }

    fun toRoman(s: String): String {
        if (!hasDevanagari(s)) return s
        val sb = StringBuilder()
        var i = 0
        val n = s.length
        while (i < n) {
            var ch = s[i]
            if (i + 1 < n && s[i + 1] == NUKTA && nuktaBase.containsKey(ch)) { ch = nuktaBase[ch]!!; i++ }
            val c = cons[ch]
            when {
                c != null -> {
                    sb.append(c)
                    val nx = if (i + 1 < n) s[i + 1] else ' '
                    when {
                        matras.containsKey(nx) -> { sb.append(matras[nx]); i++ }
                        nx == VIRAMA -> i++
                        // inherent "a": dropped at the end of a word ("kam" not "kama")
                        nx !in '\u0900'..'\u097F' || nx == 'ं' || nx == 'ँ' || nx == 'ः' -> if (nx == 'ं' || nx == 'ँ') sb.append('a')
                        else -> if (!schwaDrop(s, i + 1)) sb.append('a')
                    }
                }
                vowels.containsKey(ch) -> sb.append(vowels[ch])
                ch == 'ं' || ch == 'ँ' -> sb.append('n')
                ch == 'ः' -> sb.append('h')
                ch == '।' || ch == '॥' -> sb.append('.')
                ch in digits -> sb.append('0' + digits.indexOf(ch))
                ch == NUKTA || ch == VIRAMA || ch == '\u200D' || ch == '\u200C' -> {}
                ch in '\u0900'..'\u097F' -> {}
                else -> sb.append(ch)
            }
            i++
        }
        return fixWords(sb.toString())
    }

    /** Hindi drops the inherent "a" before the LAST consonant + vowel sign of a word (e.g. "samajhta" → "samajhta", "kamra"). */
    private fun schwaDrop(s: String, next: Int): Boolean {
        // drop if the next consonant is followed by a vowel sign and then the word ends (C a C+matra#)
        var j = next
        if (j >= s.length || cons[s[j]] == null) return false
        j++
        if (j < s.length && s[j] == NUKTA) j++
        if (j < s.length && matras.containsKey(s[j])) j++ else return false
        return j >= s.length || s[j] !in '\u0900'..'\u097F'
    }

    // common words where Roman Urdu has a usual spelling
    private val common = mapOf(
        "hain" to "hain", "hai" to "hai", "main" to "main", "mein" to "mein", "men" to "mein", "nahin" to "nahi", "nahi" to "nahi",
        "kyaa" to "kya", "kyon" to "kyun", "kyoon" to "kyun", "aur" to "aur", "bahut" to "bohat", "achchhaa" to "acha", "achchha" to "acha",
        "theek" to "theek", "thik" to "theek", "haan" to "haan", "ji" to "ji", "jee" to "ji", "aap" to "aap", "tum" to "tum", "yah" to "ye",
        "wah" to "wo", "woh" to "wo", "mujhe" to "mujhe", "kaa" to "ka", "kee" to "ki", "ki" to "ki", "ke" to "ke", "ko" to "ko", "se" to "se",
        "par" to "par", "bhee" to "bhi", "dobaara" to "dobara", "maarket" to "market", "sheekh" to "seekh", "bhi" to "bhi", "to" to "to", "naa" to "na", "jaa" to "ja", "thaa" to "tha", "thee" to "thi",
        "rahaa" to "raha", "rahee" to "rahi", "gayaa" to "gaya", "gayee" to "gayi", "kiyaa" to "kiya", "diyaa" to "diya", "liyaa" to "liya",
        "kyaa" to "kya", "ab" to "ab", "sab" to "sab", "kab" to "kab", "kahaan" to "kahan", "yahaan" to "yahan", "wahaan" to "wahan",
    )

    private fun fixWords(t: String): String = Regex("[A-Za-z]+").replace(t) { m ->
        val w = m.value
        common[w.lowercase()] ?: w
            .replace(Regex("aao$"), "ao")        // "bataao" → "batao"
            .replace(Regex("aa$"), "a")          // "karnaa" → "karna"
            .replace(Regex("ee$"), "i")          // "kahee" → "kahi"
            .replace("w", "w")
    }
}
