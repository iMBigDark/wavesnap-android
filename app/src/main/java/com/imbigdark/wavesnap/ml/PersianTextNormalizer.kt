package com.imbigdark.wavesnap.ml

/**
 * Normalizes Persian OCR output: converts Arabic Yeh/Kaf variants to standard Persian,
 * cleans redundant whitespace, and converts Persian/Arabic-Indic digits to ASCII when
 * parsing phone numbers or links.
 */
object PersianTextNormalizer {

    fun normalize(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when (ch) {
                '\u064A', '\u0649' -> sb.append('\u06CC') // ي / ى -> ی
                '\u0643' -> sb.append('\u06A9')           // ك -> ک
                '\u0629' -> sb.append('\u0647')           // ة -> ه
                '\u0640' -> Unit                          // Tatweel
                else -> sb.append(ch)
            }
        }
        return sb.toString()
            .replace(Regex("[ \\t\\x0B\\f\\r]+"), " ")
            .replace(Regex("\\u200C{2,}"), "\u200C")
            .trim()
    }

    fun toAsciiDigits(input: String): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '\u06F0'..'\u06F9' -> sb.append(('0' + (ch - '\u06F0')))
                in '\u0660'..'\u0669' -> sb.append(('0' + (ch - '\u0660')))
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun containsPersian(text: String): Boolean {
        return text.any { ch -> ch in '\u0600'..'\u06FF' }
    }
}
