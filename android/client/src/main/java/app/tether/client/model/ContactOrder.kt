package app.tether.client.model

import app.tether.core.Contact
import java.text.Collator
import java.util.Locale

/**
 * The order of the Contacts tab (Favourites and All contacts): A to Z by name, as the phone's own contacts app lists
 * them. Letters compare without case or accents (Émile next to Emma, not after Zed), Latin and Persian names each in
 * their alphabet's order; names that start with no letter (a digit, an emoji, a symbol) and nameless contacts come
 * after the letters. Equal names keep a fixed order by id, so the list does not shuffle between syncs.
 */
object ContactOrder {
    private val collator: Collator = Collator.getInstance(Locale.ROOT).apply { strength = Collator.SECONDARY }

    private fun startsWithLetter(name: String) = name.trimStart().firstOrNull()?.isLetter() == true

    val comparator: Comparator<Contact> = Comparator { a, b ->
        val la = startsWithLetter(a.name)
        val lb = startsWithLetter(b.name)
        when {
            la != lb -> if (la) -1 else 1
            else -> collator.compare(a.name.trim(), b.name.trim()).takeIf { it != 0 } ?: a.id.compareTo(b.id)
        }
    }

    fun sorted(contacts: List<Contact>): List<Contact> = contacts.sortedWith(comparator)
}
