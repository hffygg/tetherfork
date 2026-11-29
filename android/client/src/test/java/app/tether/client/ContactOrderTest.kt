package app.tether.client

import app.tether.client.model.ContactOrder
import app.tether.core.Contact
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactOrderTest {
    private fun c(id: Long, name: String) = Contact(id, name, emptyList(), emptyList(), null, false)
    private fun order(vararg names: String) = ContactOrder.sorted(names.mapIndexed { i, n -> c(i + 1L, n) }).map { it.name }

    @Test fun aToZIgnoringCase() {
        assertEquals(listOf("amy", "Bob", "zed", "Zoe"), order("Zoe", "Bob", "zed", "amy"))
    }

    @Test fun accentsSortWithTheirLetter() {
        assertEquals(listOf("Émile", "Emma", "Zed"), order("Zed", "Emma", "Émile"))
    }

    @Test fun persianNamesInAlphabetOrder() {
        assertEquals(listOf("آرش", "بهار", "سارا"), order("سارا", "آرش", "بهار"))
    }

    @Test fun persianOnlyLettersSitInTheirPlace() {
        assertEquals(listOf("بابک", "پری", "جواد", "چنگیز", "زهرا", "ژاله", "کاوه", "گلناز", "لیلا", "وحید", "هادی", "یاسمن"),
            order("یاسمن", "گلناز", "پری", "هادی", "ژاله", "چنگیز", "لیلا", "کاوه", "وحید", "زهرا", "جواد", "بابک"))
    }

    @Test fun arabicKeyboardLettersSortAsPersian() {
        // ي and ك (Arabic keyboard) with ی and ک, so the same name typed either way stays together.
        assertEquals(listOf("كامران", "کاوه", "لیلا"), order("لیلا", "کاوه", "كامران"))
        val r = order("مهرداد", "مهدي", "علی", "مهدی")
        assertEquals("علی", r[0]); assertEquals(setOf("مهدی", "مهدي"), r.subList(1, 3).toSet()); assertEquals("مهرداد", r[3])
    }

    @Test fun aSpaceComesBeforeLettersAndTheHalfSpaceIsSkipped() {
        assertEquals(listOf("علی رضا", "علی‌اکبر", "علیرضا"), order("علیرضا", "علی‌اکبر", "علی رضا"))
    }

    @Test fun latinThenPersianThenNoLetter() {
        assertEquals(listOf("Zed", "آرش", "1 Plumber"), order("1 Plumber", "آرش", "Zed"))
    }

    @Test fun namesWithoutALetterGoLast() {
        val r = order("😀 Fun", "Zed", "", "+1 555", "Amy")
        assertEquals(listOf("Amy", "Zed"), r.take(2))
        assertEquals(setOf("", "+1 555", "😀 Fun"), r.drop(2).toSet())
    }

    @Test fun leadingSpacesDoNotMatter() {
        assertEquals(listOf("  Amy", "Bob"), order("Bob", "  Amy"))
    }

    @Test fun equalNamesKeepIdOrder() {
        val list = listOf(c(5, "Sam"), c(2, "sam"), c(9, "Sam"))
        assertEquals(listOf(2L, 5L, 9L), ContactOrder.sorted(list).map { it.id })
    }
}
