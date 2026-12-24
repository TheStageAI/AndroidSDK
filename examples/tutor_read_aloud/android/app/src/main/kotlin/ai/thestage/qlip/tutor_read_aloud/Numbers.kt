package ai.thestage.qlip.tutor_read_aloud

import android.icu.text.MessageFormat
import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern

// Step 4 of the tutorial: read numbers with plain code.
//
// Runs on the text after the LLM (Step 3), which leaves every digit as
// written. Each rule turns one kind of number into the words a
// newsreader says, so the same digits are always read the same way.
// The words come from ICU's spell-out rules (RuleBasedNumberFormat,
// reached through MessageFormat) and are English; for
// another language, pass its Locale and change the few words below
// ("percent", the units, the currencies), not the code around them.
object Numbers {
    // ICU's spell-out rule sets: cardinal, ordinal and year
    private fun spell(n: Long, rules: String): String =
        MessageFormat("{0,spellout,$rules}", Locale.ENGLISH).format(arrayOf(n))

    // "1,284,500", "5.19", "112"
    private const val NUMBER = """\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?"""

    private const val MONTHS = "January|February|March|April|May|June|July|August" +
        "|September|October|November|December"

    private val currencies = mapOf(
        "€" to ("euro" to "euros"),
        "$" to ("dollar" to "dollars"),
        "£" to ("pound" to "pounds"),
        "A$" to ("Australian dollar" to "Australian dollars"),
        "US$" to ("US dollar" to "US dollars"),
        "C$" to ("Canadian dollar" to "Canadian dollars"),
        "NZ$" to ("New Zealand dollar" to "New Zealand dollars"),
    )

    private val units = mapOf(
        "km" to ("kilometre" to "kilometres"),
        "m" to ("metre" to "metres"),
        "cm" to ("centimetre" to "centimetres"),
        "kg" to ("kilogram" to "kilograms"),
        "g" to ("gram" to "grams"),
        "W" to ("watt" to "watts"),
        "kW" to ("kilowatt" to "kilowatts"),
        "L" to ("litre" to "litres"),
        "km/h" to ("kilometre per hour" to "kilometres per hour"),
        "mph" to ("mile per hour" to "miles per hour"),
        "°C" to ("degree Celsius" to "degrees Celsius"),
        "°F" to ("degree Fahrenheit" to "degrees Fahrenheit"),
    )

    fun say(text: String): String {
        var t = text
        // phone numbers: "+47 22 33 44 55", digit by digit, in groups
        t = replace(t, """\+\d{1,3}(?: \d{2,4}){2,}""") { m ->
            "plus " + m[0].drop(1).split(" ").joinToString(", ") { digits(it) }
        }
        // money: "€1,284,500", "€8", "A$2", "$4.50"
        t = replace(t, """(A\$|US\$|C\$|NZ\$|[€$£])($NUMBER)""") { m -> money(m[2], m[1]) }
        // times and time ranges: "10:00–16:30", "9:30"
        t = replace(t, """\b(\d{1,2}):(\d{2})\s*[–-]\s*(\d{1,2}):(\d{2})\b""") { m ->
            clock(m[1], m[2]) + " to " + clock(m[3], m[4])
        }
        // "08:16am", "9:30 p.m.", "10:00 AM"
        t = replace(t, """\b(\d{1,2}):(\d{2}) ?([aApP])\.?[mM]\b\.?""") { m ->
            clock(m[1], m[2]) + if (m[3].lowercase() == "a") " a.m." else " p.m."
        }
        t = replace(t, """\b(\d{1,2}):(\d{2})\b""") { m -> clock(m[1], m[2]) }
        // year ranges: "1931–1968"
        t = replace(t, """\b(1[1-9]\d\d|20\d\d)\s*[–-]\s*(1[1-9]\d\d|20\d\d)\b""") { m ->
            year(m[1].toInt()) + " to " + year(m[2].toInt())
        }
        // dates: "2 March", "May 1"
        t = replace(t, """\b(\d{1,2}) ($MONTHS)\b""") { m ->
            "the " + ordinal(m[1].toInt()) + " of " + m[2]
        }
        t = replace(t, """\b($MONTHS) (\d{1,2})\b(?!\d)""") { m ->
            m[1] + " " + ordinal(m[2].toInt())
        }
        // ordinals: "98th", "1st", "22nd"
        t = replace(t, """\b(\d{1,4})(st|nd|rd|th)\b""") { m -> ordinal(m[1].toInt()) }
        // years after a month or a preposition: "in 1872", "January 1953"
        val before = "$MONTHS|in|since|from|until|to|by|of"
        t = replace(t, """\b($before)( |, )(1[1-9]\d\d|20\d\d)\b(?![\d,.]\d)""") { m ->
            m[1] + m[2] + year(m[3].toInt())
        }
        // percentages: "18%"
        t = replace(t, """($NUMBER)\s?%""") { m -> cardinal(m[1]) + " percent" }
        // a number and a unit: "37 km", "250 W"
        val unitNames = units.keys.sortedByDescending { it.length }
            .joinToString("|") { Pattern.quote(it) }
        t = replace(t, """($NUMBER) ?($unitNames)(?![\w/])""") { m ->
            val (one, many) = units.getValue(m[2])
            cardinal(m[1]) + " " + if (m[1] == "1") one else many
        }
        // every other number: "112", "12,000", "5.19"
        t = replace(t, NUMBER) { m -> cardinal(m[0]) }
        return t
    }

    // 1284500 -> "one million two hundred eighty-four thousand five hundred"
    private fun words(n: Long): String = spell(n, "%spellout-cardinal")

    // "5.19" -> "five point one nine", "12,000" -> "twelve thousand"
    private fun cardinal(s: String): String {
        val parts = s.replace(",", "").split(".")
        val whole = words(parts[0].toLongOrNull() ?: 0)
        return if (parts.size > 1) "$whole point ${digits(parts[1])}" else whole
    }

    // "47" -> "four seven"
    private fun digits(s: String) =
        s.filter { it.isDigit() }.map { words(it.digitToInt().toLong()) }.joinToString(" ")

    // 1 -> "first", 30 -> "thirtieth", 22 -> "twenty-second"
    private fun ordinal(n: Int): String = spell(n.toLong(), "%spellout-ordinal")

    // 1872 -> "eighteen seventy-two", 2009 -> "two thousand nine",
    // 1905 -> "nineteen oh-five", 1900 -> "nineteen hundred"
    private fun year(y: Int): String = spell(y.toLong(), "%spellout-numbering-year")

    // "10", "00" -> "ten o'clock"; "16", "30" -> "sixteen thirty"
    private fun clock(h: String, m: String): String {
        val hour = words(h.toLong())
        val minute = m.toInt()
        if (minute == 0) return "$hour o'clock"
        return hour + " " + if (minute < 10) "oh-" + words(minute.toLong()) else words(minute.toLong())
    }

    // Large amounts in a short form that stays true:
    // €1,284,500 -> "over one point two million euros".
    // "$4.50" -> "four dollars fifty".
    private fun money(amount: String, sign: String): String {
        val (one, many) = currencies[sign] ?: ("" to "")
        val plain = amount.replace(",", "")
        val value = plain.toDoubleOrNull() ?: 0.0
        if (value >= 1_000_000) {
            val tenths = (value / 100_000).toLong()
            val exact = tenths * 100_000.0 == value
            val m = if (tenths % 10 == 0L) words(tenths / 10)
            else words(tenths / 10) + " point " + words(tenths % 10)
            return (if (exact) "" else "over ") + m + " million " + many
        }
        val parts = plain.split(".")
        val whole = parts[0].toLongOrNull() ?: 0
        var said = words(whole) + " " + if (whole == 1L) one else many
        val cents = parts.getOrNull(1)?.toLongOrNull() ?: 0
        if (cents > 0) said += " " + words(cents)
        return said
    }

    // Replace every match of a pattern; m[0] is the match, m[1]... groups.
    private fun replace(text: String, pattern: String, with: (List<String>) -> String): String {
        val matcher: Matcher = Pattern.compile(pattern).matcher(text)
        val out = StringBuilder()
        while (matcher.find()) {
            val groups = (0..matcher.groupCount()).map { matcher.group(it) ?: "" }
            matcher.appendReplacement(out, Matcher.quoteReplacement(with(groups)))
        }
        matcher.appendTail(out)
        return out.toString()
    }
}
