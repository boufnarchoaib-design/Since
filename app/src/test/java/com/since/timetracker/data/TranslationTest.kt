package com.since.timetracker.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.Locale

class TranslationTest {
    private val original = Locale.getDefault()
    private val placeholder = Regex("\\{\\w+\\}")

    @Before
    fun useArabic() = Locale.setDefault(Locale("ar", "DZ"))

    @After
    fun restoreLanguage() = Locale.setDefault(original)

    /** Finds every tr("...") in the source, so a new text can't be forgotten. */
    @Test
    fun everyTextHasArabic() {
        val call = Regex("\\btr\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
        val texts = File("src/main/java").walk().filter { it.extension == "kt" }
            .flatMap { file -> call.findAll(file.readText()).map { unescape(it.groupValues[1]) } }
            .toSet()
        assertTrue("Found only ${texts.size} texts, is the path right?", texts.size > 200)
        assertEquals(emptyList<String>(), texts.filter { it !in ARABIC })
    }

    @Test
    fun choicesQuestionsAndCategoriesAreArabic() {
        val labels = NotifFrequency.entries.map { it.label } + SortMode.entries.map { it.label } +
            ThemeMode.entries.map { it.label } + LockCounter.entries.map { it.label } +
            CameraSpot.entries.map { it.label } +
            SecurityQuestions.IDS.map { SecurityQuestions.text(it)!! } + CATEGORIES.map { tr(it) }
        assertEquals(emptyList<String>(), labels.filter { it.contains(Regex("[A-Za-z]")) })
    }

    @Test
    fun placeholdersSurviveTranslation() {
        ARABIC.forEach { (english, arabic) ->
            assertEquals(
                english,
                placeholder.findAll(english).map { it.value }.sorted().toList(),
                placeholder.findAll(arabic).map { it.value }.sorted().toList()
            )
        }
    }

    /** Egypt writes other digits by default, Algeria doesn't. */
    @Test
    fun arabicKeepsWesternDigits() {
        Locale.setDefault(Locale("ar", "EG"))
        val texts = listOf(
            DateMath.formatNumber(1433),
            DateMath.formatDate("2025-10-22"),
            DateMath.formatTimestamp(1_760_000_000_000L),
            DateMath.timeOnlyClockText(false),
            tr("Up to {0} dates", 3)
        )
        texts.forEach { text ->
            assertTrue(text, text.any { it in '0'..'9' } && text.none { it.isDigit() && it !in '0'..'9' })
        }
        assertEquals("21:05", westernDigits("\u0662\u0661:\u0660\u0665").toString())
    }

    @Test
    fun arabicPluralsFollowTheNumber() {
        fun days(n: Int) = DateMath.plural(n, TimeUnitName.DAY).filterNot { it.isDigit() || it in ",.\u066C" }.trim()
        assertEquals("يوم واحد", days(1))
        assertEquals("يومين", days(2))
        assertEquals("أيام", days(3))
        assertEquals("أيام", days(110))
        assertEquals("يومًا", days(11))
        assertEquals("يومًا", days(1299))
        assertEquals("يوم", days(100))
        assertEquals("يوم", days(2000))
    }

    @Test
    fun titlesWithBracesAreNotTreatedAsPlaceholders() {
        assertEquals("مرّ {1} على {0}!", tr("It\u2019s been {0} since {1}!", "{1}", "{0}"))
    }

    private fun unescape(text: String) = text
        .replace(Regex("\\\\u([0-9a-fA-F]{4})")) { it.groupValues[1].toInt(16).toChar().toString() }
        .replace("\\n", "\n").replace("\\\"", "\"")
}
