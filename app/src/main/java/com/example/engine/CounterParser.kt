package com.example.engine

/**
 * Pure Kotlin parser for extracting the total displayed numbers count from
 * rendered counter strings below the phone numbers grid (and never by counting
 * individual phone number cards).
 */
object CounterParser {

    private val PHONE_NUMBER_REGEX = Regex("""(?:\+?20)?0?1[0125][\s\-]?\d{3,4}[\s\-]?\d{4,}""")
    private val PRICE_REGEX = Regex("""\b\d[\d,]*\s*(?:egp|le|l\.e\.|جنيه|ج\.م)\b""", RegexOption.IGNORE_CASE)

    // Priority 1: "Showing 1 - 12 of 482", "1-10 of 1,245", "عرض 1 - 12 من أصل 482"
    private val RANGE_OF_TOTAL_REGEXES = listOf(
        Regex("""(?:showing|displaying|viewing)?\s*\d[\d,]*\s*[-–—toإلى]+\s*\d[\d,]*\s+(?:of|out\s+of|from)\s+([\d,]+)""", RegexOption.IGNORE_CASE),
        Regex("""(?:عرض|إظهار)?\s*\d[\d,]*\s*[-–—إلى]+\s*\d[\d,]*\s+من(?:\s+أصل)?\s+([\d,]+)""")
    )

    // Priority 2: Explicit total/results/numbers wording
    private val EXPLICIT_TOTAL_REGEXES = listOf(
        Regex("""(?:total(?:\s+numbers|\s+results|\s+items|\s+available)?|available\s+numbers|results)\s*[:\-]?\s*([\d,]+)""", RegexOption.IGNORE_CASE),
        Regex("""([\d,]+)\s*(?:available\s+numbers?|special\s+numbers?|red\s+numbers?|numbers?|results?|items?)\b""", RegexOption.IGNORE_CASE),
        Regex("""(?:إجمالي(?:\s+الأرقام)?|العدد\s+الإجمالي|عدد\s+الأرقام|إجمالي)\s*[:\-]?\s*([\d,]+)"""),
        Regex("""([\d,]+)\s*(?:رقم(?:اً|ا)?\s*متاح(?:اً|ا)?|أرقام|رقم|نتيجة)"""),
        Regex("""(?:of|out\s+of)\s+([\d,]+)\b""", RegexOption.IGNORE_CASE),
        Regex("""من(?:\s+أصل)?\s+([\d,]+)\b""")
    )

    // Page-only pattern to avoid confusing "Page 1 of 12" with total numbers
    private val PAGE_OF_REGEX = Regex("""\bpage\s+\d+\s+of\s+\d+\b""", RegexOption.IGNORE_CASE)
    private val ARABIC_PAGE_OF_REGEX = Regex("""صفحة\s+\d+\s+من\s+\d+""")

    data class ParsedCandidate(
        val count: Int,
        val rawText: String,
        val score: Int
    )

    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                in '۰'..'۹' -> sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun extractFromPinnedText(rawText: String): Int? {
        val normalized = normalizeDigits(rawText).trim()
        if (normalized.isEmpty()) return null

        // First try structured counter patterns in case user pinned "Showing 1-12 of 482"
        extractFromCounterText(normalized)?.let { return it }

        // Otherwise extract standalone integer from pinned counter node, excluding phone numbers
        val cleaned = PHONE_NUMBER_REGEX.replace(normalized, " ")
            .let { PRICE_REGEX.replace(it, " ") }
        val match = Regex("""\b(\d{1,7}(?:,\d{3})*)\b""").findAll(cleaned).lastOrNull() ?: return null
        val value = match.groupValues[1].replace(",", "").toIntOrNull() ?: return null
        return value.takeIf { it in 0..9_999_999 }
    }

    fun extractFromCounterText(rawText: String): Int? {
        val normalized = normalizeDigits(rawText).trim()
        if (normalized.isEmpty()) return null

        // Remove phone numbers and prices so they never interfere
        val sanitized = PHONE_NUMBER_REGEX.replace(normalized, " ")
            .let { PRICE_REGEX.replace(it, " ") }

        for (regex in RANGE_OF_TOTAL_REGEXES) {
            val match = regex.find(sanitized)
            if (match != null) {
                val parsed = parseIntToken(match.groupValues[1])
                if (parsed != null) return parsed
            }
        }

        // Strip "Page X of Y" before checking generic "of Z"
        val withoutPageInfo = ARABIC_PAGE_OF_REGEX.replace(
            PAGE_OF_REGEX.replace(sanitized, " "),
            " "
        )

        for (regex in EXPLICIT_TOTAL_REGEXES) {
            val match = regex.find(withoutPageInfo)
            if (match != null) {
                val parsed = parseIntToken(match.groupValues[1])
                if (parsed != null) return parsed
            }
        }

        return null
    }

    fun pickBestCandidate(domCandidates: List<Pair<String, Int>>): ParsedCandidate? {
        val scored = domCandidates.mapNotNull { (text, domScore) ->
            val normalized = normalizeDigits(text).trim()
            if (normalized.isEmpty() || PHONE_NUMBER_REGEX.matches(normalized)) return@mapNotNull null

            val count = extractFromCounterText(normalized)
            if (count != null) {
                var bonus = 0
                if (RANGE_OF_TOTAL_REGEXES.any { it.containsMatchIn(normalized) }) bonus += 80
                if (normalized.contains("number", ignoreCase = true) || normalized.contains("رقم") || normalized.contains("أرقام")) bonus += 35
                if (normalized.contains("result", ignoreCase = true) || normalized.contains("total", ignoreCase = true) || normalized.contains("إجمالي")) bonus += 25
                ParsedCandidate(count = count, rawText = text.trim(), score = domScore + bonus)
            } else {
                null
            }
        }

        return scored.maxByOrNull { it.score }
    }

    private fun parseIntToken(token: String): Int? {
        val cleaned = token.replace(",", "").trim()
        if (cleaned.startsWith("0") && cleaned.length > 1) return null
        val value = cleaned.toIntOrNull() ?: return null
        return value.takeIf { it in 0..9_999_999 }
    }
}
