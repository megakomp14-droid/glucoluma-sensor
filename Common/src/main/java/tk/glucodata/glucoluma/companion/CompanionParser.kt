/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma.companion

/** Finds a glucose value in the text of a notification. Returns mg/dL or null. */
object CompanionParser {
    private val time = Regex("""\b\d{1,2}[:.]\d{2}(\s?[AaPp][Mm])?\b""")
    private val notGlucose = Regex("""(?i)\b\d+([.,]\d+)?\s*(%|min|mins|мин|хв|h\b|ч\b|год|day|days|дн|д\.|sec|сек|°|bpm|u\b|ед|од)""")
    private val number = Regex("""(?<![\d.,])(\d{1,3}(?:[.,]\d)?)(?![\d])""")

    fun parse(texts: List<CharSequence?>): Double? {
        val all = texts.filterNotNull().joinToString(" \n ") { it.toString() }
        if (all.isBlank()) return null
        val lower = all.lowercase()
        val saysMmol = "mmol" in lower || "ммоль" in lower
        val saysMg = "mg/dl" in lower || "mg/dl" in lower.replace(" ", "") || "мг/дл" in lower
        if (Regex("""\b(lo|low)\b""").containsMatchIn(lower) && number.find(all) == null) return 39.0
        val cleaned = all.replace(time, " ").replace(notGlucose, " ")
        for (m in number.findAll(cleaned)) {
            val raw = m.groupValues[1]
            val v = raw.replace(',', '.').toDoubleOrNull() ?: continue
            val hasDecimal = raw.contains('.') || raw.contains(',')
            val mgdl = when {
                saysMmol && v in 1.1..33.3 -> v * 18.0182
                saysMg && !hasDecimal && v in 39.0..500.0 -> v
                hasDecimal && v in 1.1..33.3 -> v * 18.0182
                !hasDecimal && v in 40.0..500.0 && !saysMmol -> v
                else -> null
            }
            if (mgdl != null) return mgdl
        }
        return null
    }
}
