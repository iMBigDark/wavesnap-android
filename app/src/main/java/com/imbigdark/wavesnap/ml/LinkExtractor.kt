package com.imbigdark.wavesnap.ml

/**
 * Pure Kotlin extractor for URLs, email addresses, and phone numbers
 * supporting both Persian (۰-۹) and ASCII (0-9) digits.
 */
object LinkExtractor {

    enum class LinkType {
        URL,
        EMAIL,
        PHONE,
    }

    data class ExtractedLink(
        val type: LinkType,
        val displayValue: String,
        val launchUri: String,
    )

    private val urlRegex = Regex(
        pattern = """(?i)\b((?:https?://)?(?:www\.)?[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z]{2,24})+(?:/[^\s<>"{}|\\^`\[\]]*)?)""",
    )
    private val emailRegex = Regex(
        pattern = """(?i)\b([a-z0-9._%+\-]+@[a-z0-9.\-]+\.[a-z]{2,24})\b""",
    )
    private val phoneRegex = Regex(
        pattern = """(?<!\d)(\+?[\d۰-۹٠-٩][\d۰-۹٠-٩\s\-().]{6,18}[\d۰-۹٠-٩])(?!\d)""",
    )

    fun extract(text: String): List<ExtractedLink> {
        if (text.isBlank()) return emptyList()
        val results = mutableListOf<ExtractedLink>()
        val seen = mutableSetOf<String>()

        // 1. Emails first so domain part isn't re-captured as a bare URL.
        emailRegex.findAll(text).forEach { match ->
            val email = match.groupValues[1].trimTrailingPunctuation()
            val key = "mail:${email.lowercase()}"
            if (seen.add(key)) {
                results.add(ExtractedLink(LinkType.EMAIL, email, "mailto:$email"))
            }
        }
        val emailDomains = results.map { it.displayValue.substringAfter('@').lowercase() }.toSet()

        // 2. URLs
        urlRegex.findAll(text).forEach { match ->
            val raw = match.groupValues[1].trimTrailingPunctuation()
            val startIdx = match.range.first
            // Skip if preceded by '@' (part of an email)
            if (startIdx > 0 && text[startIdx - 1] == '@') return@forEach
            if (raw.lowercase() in emailDomains && !raw.startsWith("http", ignoreCase = true)) return@forEach
            // Avoid matching version numbers or short abbreviations like "a.b"
            if (!raw.contains("://") && raw.substringAfterLast('.').length < 2) return@forEach

            val normalizedUri = if (raw.startsWith("http://", ignoreCase = true) ||
                raw.startsWith("https://", ignoreCase = true)
            ) {
                raw
            } else {
                "https://$raw"
            }
            val key = "url:${normalizedUri.lowercase()}"
            if (seen.add(key)) {
                results.add(ExtractedLink(LinkType.URL, raw, normalizedUri))
            }
        }

        // 3. Phone numbers (supports Persian/Arabic digits)
        phoneRegex.findAll(text).forEach { match ->
            val raw = match.groupValues[1].trim()
            val ascii = PersianTextNormalizer.toAsciiDigits(raw)
                .replace(Regex("[^+0-9]"), "")
            val digitCount = ascii.count { it.isDigit() }
            if (digitCount in 8..15) {
                val key = "tel:$ascii"
                if (seen.add(key)) {
                    results.add(ExtractedLink(LinkType.PHONE, raw, "tel:$ascii"))
                }
            }
        }

        return results
    }

    private fun String.trimTrailingPunctuation(): String {
        var s = this
        while (s.isNotEmpty() && s.last() in charArrayOf('.', ',', ';', ':', '!', '?', ')', ']', '}', '،', '؛', '؟')) {
            s = s.dropLast(1)
        }
        return s
    }
}
