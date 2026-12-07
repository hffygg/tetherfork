package app.tether.client

import app.tether.client.model.ChatCategory
import app.tether.client.model.ChatIndex
import app.tether.client.model.ChatSort
import app.tether.client.model.Search
import app.tether.client.model.ThreadSearch
import app.tether.core.Sms
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSearchTest {
    private fun sms(id: Long, thread: Long, body: String, date: Long = id, box: Int = 1) =
        Sms(id, thread, "+10000000001", body, date, box, true, null)

    @Test fun theIndexFindsTextsAndIsKeptUntilTheTextsChange() {
        val texts = listOf(sms(1, 7, "Meet at the Café"), sms(2, 7, "ok"), sms(3, 8, "سلام علي"))
        val index = ChatIndex()
        assertSame(index, index.of(texts))
        assertTrue(index.textHas(7, Search.fold("cafe")))
        assertTrue("Arabic letter forms fold", index.textHas(8, Search.fold("علی")))
        assertFalse(index.textHas(8, Search.fold("cafe")))
        // A new list of texts (as ClientState replaces it): searched afresh.
        index.of(texts + sms(4, 8, "dinner"))
        assertTrue(index.textHas(8, Search.fold("dinner")))
    }

    @Test fun categoriesFollowHandMovesAndTheTexts() {
        val sort = ChatSort(null) {}
        val index = ChatIndex().of(listOf(sms(1, 7, "hi")))
        assertEquals(setOf(ChatCategory.PERSONAL), index.categories(sort, 7, "+10000000001", isContact = true))
        sort.move(listOf(7L), setOf(ChatCategory.BANKING))
        assertEquals(setOf(ChatCategory.BANKING), index.categories(sort, 7, "+10000000001", isContact = true))
    }

    @Test fun searchInAChat() {
        val msgs = listOf(sms(1, 7, "The bus is late"), sms(2, 7, "no"), sms(3, 7, "BUS again, bus"))
        val s = ThreadSearch()
        assertEquals(listOf(1L, 3L), s.matches(msgs, "bus"))
        assertEquals(emptyList<Long>(), s.matches(msgs, "  "))
        assertEquals(listOf(0..2, 11..13), ThreadSearch.spans("BUS again, bus", "bus"))
        assertEquals(emptyList<IntRange>(), ThreadSearch.spans("x", " "))
        // Up goes back in time, down forward; both go round; nothing to show without matches.
        assertEquals(3L, ThreadSearch.step(listOf(1L, 3L), null, older = true))
        assertEquals(1L, ThreadSearch.step(listOf(1L, 3L), 3L, older = true))
        assertEquals(3L, ThreadSearch.step(listOf(1L, 3L), 1L, older = true))
        assertEquals(1L, ThreadSearch.step(listOf(1L, 3L), 3L, older = false))
        assertNull(ThreadSearch.step(emptyList(), null, older = true))
    }
}
