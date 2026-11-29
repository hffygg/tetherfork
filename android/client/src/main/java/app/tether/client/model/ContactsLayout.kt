package app.tether.client.model

import app.tether.core.Contact
import java.text.Normalizer
import java.util.Locale

/**
 * The Contacts tab as the list shows it: optional Favourites card at the top, followed by every contact grouped under
 * its alphabet heading (A–Z, then Persian letters in Persian alphabet order, then # for digits/symbols/nameless), each
 * section inside one rounded card like Recents and Samsung Contacts. Pure (no Android calls), so it is unit tested.
 *
 * Does not re-sort [contacts]: it assumes the list is already in [ContactOrder] and groups the contacts that share
 * the same [sectionOf] heading, each letter once, keeping their order within it.
 */
object ContactsLayout {
    /** Where a contact sits in its section's card (for its rounded corners and divider). */
    enum class Pos { ONLY, FIRST, MIDDLE, LAST }

    sealed class Item {
        /** Section heading: [key] is the short index label ("★", "A", "آ", "#"), [label] is the displayed title. */
        data class Header(val key: String, val label: String, val count: Int, val isFavourites: Boolean = false) : Item()

        /** One contact row inside [section]'s card. */
        data class Line(val contact: Contact, val pos: Pos, val section: String, val isFavourites: Boolean = false) : Item()
    }

    const val FAVOURITES_KEY = "★"
    const val OTHER_KEY = "#"

    private const val PERSIAN_ALPHABET = "آابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی"
    private val persianCanonical: Map<Char, Char> = HashMap<Char, Char>().apply {
        PERSIAN_ALPHABET.forEach { put(it, it) }
        mapOf(
            'أ' to 'ا', 'إ' to 'ا', 'ٱ' to 'ا', 'ء' to 'ا', 'ؤ' to 'و',
            'ي' to 'ی', 'ى' to 'ی', 'ئ' to 'ی', 'ك' to 'ک', 'ة' to 'ه', 'ۀ' to 'ه',
        ).forEach { (k, v) -> put(k, v) }
    }

    /** Latin letters that accents can't be stripped from (Æsa under A, Øyvind under O, ßeta under S, not their own section). */
    private val latinBase: Map<Char, Char> = mapOf(
        'Æ' to 'A', 'æ' to 'A', 'Ø' to 'O', 'ø' to 'O', 'Œ' to 'O', 'œ' to 'O', 'Ł' to 'L', 'ł' to 'L',
        'Đ' to 'D', 'đ' to 'D', 'Ð' to 'D', 'ð' to 'D', 'Þ' to 'T', 'þ' to 'T', 'ß' to 'S', 'ı' to 'I',
    )

    /**
     * The alphabet section key for [name], matching [ContactOrder]'s grouping:
     * - Persian letters (and Arabic-keyboard equivalents) map to their canonical Persian letter.
     * - Latin and other letters strip accents and uppercase (Émile → "E").
     * - Digits, emojis, symbols and blank names go under "#".
     */
    fun sectionOf(name: String): String {
        val first = name.trimStart().firstOrNull() ?: return OTHER_KEY
        persianCanonical[first]?.let { return it.toString() }
        if (!first.isLetter()) return OTHER_KEY
        latinBase[first]?.let { return it.toString() }
        val base = Normalizer.normalize(first.toString(), Normalizer.Form.NFD).firstOrNull { it.isLetter() } ?: first
        return base.toString().uppercase(Locale.ROOT)
    }

    /**
     * Builds the flat list of section headers and card lines for [contacts] (already in [ContactOrder]).
     * When [showFavourites] is true and any contacts are starred, a Favourites card is placed first.
     */
    fun build(contacts: List<Contact>, favouritesLabel: String, showFavourites: Boolean = true): List<Item> {
        val out = ArrayList<Item>()
        fun appendSection(key: String, label: String, group: List<Contact>, isFavourites: Boolean) {
            if (group.isEmpty()) return
            out += Item.Header(key, label, group.size, isFavourites)
            group.forEachIndexed { i, c ->
                val pos = when {
                    group.size == 1 -> Pos.ONLY
                    i == 0 -> Pos.FIRST
                    i == group.lastIndex -> Pos.LAST
                    else -> Pos.MIDDLE
                }
                out += Item.Line(c, pos, key, isFavourites)
            }
        }
        if (showFavourites) {
            val favs = contacts.filter { it.starred }
            appendSection(FAVOURITES_KEY, favouritesLabel, favs, isFavourites = true)
        }
        // One section per letter, in the order the letters first appear: a name the collator places apart from its
        // letter (Øyvind after Z) still joins that letter's card instead of opening a second one.
        val sections = LinkedHashMap<String, MutableList<Contact>>()
        for (c in contacts) sections.getOrPut(sectionOf(c.name)) { ArrayList() } += c
        sections.forEach { (key, group) -> appendSection(key, key, group, isFavourites = false) }
        return out
    }

    /** The section key at list position [pos] (for the floating scroll bubble). */
    fun sectionAt(items: List<Item>, pos: Int): String? = when (val i = items.getOrNull(pos)) {
        is Item.Header -> i.key
        is Item.Line -> i.section
        null -> null
    }

    /** Every section's (key, list index) in order, for the fast-scroll alphabet rail. */
    fun indexPositions(items: List<Item>): List<Pair<String, Int>> =
        items.mapIndexedNotNull { idx, item -> (item as? Item.Header)?.let { it.key to idx } }

    /** Contact ids belonging to the item at [pos] (a single contact, or every contact under a tapped section header). */
    fun idsOf(items: List<Item>, pos: Int): List<Long> = when (val item = items.getOrNull(pos)) {
        is Item.Line -> listOf(item.contact.id)
        is Item.Header -> items.filterIsInstance<Item.Line>()
            .filter { it.section == item.key && it.isFavourites == item.isFavourites }
            .map { it.contact.id }
        null -> emptyList()
    }
}
