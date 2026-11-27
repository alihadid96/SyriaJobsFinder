package com.syriajobs.finder.domain

import java.text.Normalizer

/** Same rules as collector/sjf/normalize.py so phone search matches feed text. */
object TextNorm {
    private val tashkeel = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val nonWord = Regex("[^\\p{L}\\p{N}&+#\\-/ ]+")
    private val spaces = Regex("\\s+")
    private val arabic = Regex("[\\u0600-\\u06FF]")

    private val charMap = mapOf(
        'أ' to 'ا', 'إ' to 'ا', 'آ' to 'ا', 'ٱ' to 'ا', 'ة' to 'ه', 'ى' to 'ي', 'ؤ' to 'و', 'ئ' to 'ي',
        'ڤ' to 'ف', 'گ' to 'ك', 'ک' to 'ك', 'ی' to 'ي',
        '٠' to '0', '١' to '1', '٢' to '2', '٣' to '3', '٤' to '4', '٥' to '5', '٦' to '6', '٧' to '7', '٨' to '8', '٩' to '9',
        '۰' to '0', '۱' to '1', '۲' to '2', '۳' to '3', '۴' to '4', '۵' to '5', '۶' to '6', '۷' to '7', '۸' to '8', '۹' to '9',
    )

    fun normalize(text: String?): String {
        if (text.isNullOrEmpty()) return ""
        var t = Normalizer.normalize(text, Normalizer.Form.NFKC)
        t = tashkeel.replace(t, "")
        val sb = StringBuilder(t.length)
        for (c in t) sb.append(charMap[c] ?: c)
        t = sb.toString().lowercase().replace('_', ' ')
        t = nonWord.replace(t, " ")
        return spaces.replace(t, " ").trim()
    }

    fun hasArabic(s: String) = arabic.containsMatchIn(s)

    /** Latin terms must start at a word boundary (prefix match so "account" finds
     *  "accountant"); Arabic terms match anywhere (handles ال / و / ب prefixes). */
    fun containsTerm(normText: String, normTerm: String, prefix: Boolean = true): Boolean {
        if (normTerm.isEmpty()) return false
        if (hasArabic(normTerm)) return normText.contains(normTerm)
        var from = 0
        while (true) {
            val i = normText.indexOf(normTerm, from)
            if (i < 0) return false
            val startOk = i == 0 || !normText[i - 1].isLetterOrDigit()
            val end = i + normTerm.length
            val endOk = prefix || end >= normText.length || !normText[end].isLetterOrDigit()
            if (startOk && endOk) return true
            from = i + 1
        }
    }

    fun levenshtein(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (cur[j] < rowMin) rowMin = cur[j]
            }
            if (rowMin > max) return max + 1
            val tmp = prev; prev = cur; cur = tmp
        }
        return prev[b.length]
    }
}
