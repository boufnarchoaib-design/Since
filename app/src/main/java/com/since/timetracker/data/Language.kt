package com.since.timetracker.data

import java.util.Locale

/** The app's text follows the phone's language: Arabic when it is set to Arabic, otherwise English. */
val isArabic: Boolean get() = Locale.getDefault().language == "ar"

/** The phone's language, but Arabic keeps the digits 0 to 9. Use it for every number and date. */
val numberLocale: Locale
    get() = Locale.getDefault().let {
        if (it.language != "ar") it
        else Locale.Builder().setLocale(it).setUnicodeLocaleKeyword("nu", "latn").build()
    }

/** For text from Android that already has Arabic digits in it. */
fun westernDigits(text: CharSequence): CharSequence =
    if (text.none { it in '\u0660'..'\u0669' }) text
    else text.map { if (it in '\u0660'..'\u0669') '0' + (it - '\u0660') else it }.joinToString("")

private val PLACEHOLDER = Regex("\\{(\\d)\\}")

/**
 * Translates [text], then fills {0}, {1}... with [args]. The English text is the key, so every
 * text passed here needs an entry in [ARABIC]. TranslationTest fails if one is missing.
 */
fun tr(text: String, vararg args: Any): String {
    val pattern = if (isArabic) ARABIC[text] ?: text else text
    if (args.isEmpty()) return pattern
    return PLACEHOLDER.replace(pattern) {
        when (val arg = args.getOrNull(it.groupValues[1].toInt())) {
            null -> it.value
            is Int -> DateMath.formatNumber(arg)
            else -> arg.toString()
        }
    }
}

enum class TimeUnitName(val one: String, val many: String, val arabic: ArabicPlural) {
    SECOND("second", "seconds", ArabicPlural("ثانية واحدة", "ثانيتين", "ثوانٍ", "ثانية", "ثانية")),
    MINUTE("minute", "minutes", ArabicPlural("دقيقة واحدة", "دقيقتين", "دقائق", "دقيقة", "دقيقة")),
    HOUR("hour", "hours", ArabicPlural("ساعة واحدة", "ساعتين", "ساعات", "ساعة", "ساعة")),
    DAY("day", "days", ArabicPlural("يوم واحد", "يومين", "أيام", "يومًا", "يوم")),
    WEEK("week", "weeks", ArabicPlural("أسبوع واحد", "أسبوعين", "أسابيع", "أسبوعًا", "أسبوع")),
    MONTH("month", "months", ArabicPlural("شهر واحد", "شهرين", "أشهر", "شهرًا", "شهر")),
    YEAR("year", "years", ArabicPlural("سنة واحدة", "سنتين", "سنوات", "سنة", "سنة")),
    MOMENT("moment", "moments", ArabicPlural("ذكرى واحدة", "ذكريين", "ذكريات", "ذكرى", "ذكرى"))
}

/** Arabic counts differently for one, two, 3 to 10, 11 to 99, and round hundreds. */
class ArabicPlural(
    private val one: String,
    private val two: String,
    private val few: String,
    private val many: String,
    private val other: String
) {
    fun format(value: Long): String {
        val number = DateMath.formatNumber(value)
        return when {
            value == 1L -> one
            value == 2L -> two
            value % 100 in 3..10 -> "$number $few"
            value % 100 in 11..99 -> "$number $many"
            else -> "$number $other"
        }
    }
}
