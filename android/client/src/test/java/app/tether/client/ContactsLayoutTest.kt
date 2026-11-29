package app.tether.client

import app.tether.client.model.ContactOrder
import app.tether.client.model.ContactsLayout
import app.tether.client.model.ContactsLayout.Item
import app.tether.client.model.ContactsLayout.Pos
import app.tether.core.Contact
import org.junit.Assert.assertEquals
import org.junit.Test

class ContactsLayoutTest {
    private fun c(id: Long, name: String, starred: Boolean = false) = Contact(id, name, emptyList(), emptyList(), null, starred)

    @Test fun sectionOfHandlesLatinAccentsPersianArabicAndSymbols() {
        assertEquals("A", ContactsLayout.sectionOf("amy"))
        assertEquals("E", ContactsLayout.sectionOf("Émile"))
        assertEquals("آ", ContactsLayout.sectionOf("آرش"))
        assertEquals("ا", ContactsLayout.sectionOf("أحمد"))
        assertEquals("پ", ContactsLayout.sectionOf("پری"))
        assertEquals("ی", ContactsLayout.sectionOf("ياسمن"))
        assertEquals("ک", ContactsLayout.sectionOf("كامران"))
        assertEquals("#", ContactsLayout.sectionOf("+1 555"))
        assertEquals("#", ContactsLayout.sectionOf("😀 Fun"))
        assertEquals("#", ContactsLayout.sectionOf(""))
    }

    @Test fun buildsFavouritesAndAlphabetCardsInContactOrder() {
        val sorted = ContactOrder.sorted(listOf(
            c(1, "Bob"),
            c(2, "Ada", starred = true),
            c(3, "Alice"),
            c(4, "پری"),
            c(5, "بابک"),
            c(6, "1 Plumber"),
        ))
        val items = ContactsLayout.build(sorted, "Favourites", showFavourites = true)
        val headers = items.filterIsInstance<Item.Header>().map { it.key to it.count }
        assertEquals(listOf("★" to 1, "A" to 2, "B" to 1, "ب" to 1, "پ" to 1, "#" to 1), headers)

        val aLines = items.filterIsInstance<Item.Line>().filter { it.section == "A" }
        assertEquals(listOf(Pos.FIRST, Pos.LAST), aLines.map { it.pos })
        val bLine = items.filterIsInstance<Item.Line>().single { it.section == "B" }
        assertEquals(Pos.ONLY, bLine.pos)
    }

    @Test fun indexPositionsAndSectionIdsMatchHeaders() {
        val sorted = ContactOrder.sorted(listOf(c(1, "Ada", starred = true), c(2, "Alice"), c(3, "Bob")))
        val items = ContactsLayout.build(sorted, "Favourites", showFavourites = true)
        val index = ContactsLayout.indexPositions(items)
        assertEquals(listOf("★", "A", "B"), index.map { it.first })
        val aHeaderPos = index.first { it.first == "A" }.second
        assertEquals(listOf(1L, 2L), ContactsLayout.idsOf(items, aHeaderPos))
        assertEquals("A", ContactsLayout.sectionAt(items, aHeaderPos))
        assertEquals("A", ContactsLayout.sectionAt(items, aHeaderPos + 1))
    }

    @Test fun eachLetterHasOneCardEvenForLettersWithoutAccentsToStrip() {
        val names = listOf("Oliver", "Øyvind", "Oscar", "Lena", "Łukasz", "Ada", "Æsa", "Axel", "Sam", "ßeta", "Sue")
        val sorted = ContactOrder.sorted(names.mapIndexed { i, n -> c(i + 1L, n) })
        val headers = ContactsLayout.build(sorted, "Favourites", showFavourites = false).filterIsInstance<Item.Header>()
        assertEquals(listOf("A" to 3, "L" to 2, "O" to 3, "S" to 3), headers.map { it.key to it.count })
    }

    @Test fun hidesFavouritesWhenSearching() {
        val sorted = ContactOrder.sorted(listOf(c(1, "Ada", starred = true), c(2, "Bob")))
        val items = ContactsLayout.build(sorted, "Favourites", showFavourites = false)
        assertEquals(listOf("A", "B"), items.filterIsInstance<Item.Header>().map { it.key })
    }
}
