package app.tether.client.model

import app.tether.core.Contact
import java.text.Collator
import java.util.Locale

/**
 * The order of the Contacts tab (Favourites and All contacts): A to Z by name, as the phone's own contacts app lists
 * them. Letters compare without case or accents (Émile next to Emma, not after Zed). Names in Persian script come
 * after the Latin ones, in the Persian alphabet's order (پ after ب, چ after ج, ژ after ز, گ after ک, و ه ی last),
 * with the Arabic-keyboard ي and ك taken as ی and ک. Names that start with no letter (a digit, an emoji, a symbol)
 * and nameless contacts come last. Equal names keep a fixed order by id, so the list does not shuffle between syncs.
 */
object ContactOrder {
    private val collator: Collator = Collator.getInstance(Locale.ROOT).apply { strength = Collator.SECONDARY }

    /** The Persian alphabet, each letter's place its rank; other spellings of a letter share it. */
    private const val ALPHABET = "آابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی"
    private val rank: Map<Char, Int> = HashMap<Char, Int>().apply {
        ALPHABET.forEachIndexed { i, ch -> put(ch, i) }
        // أ إ ٱ with ا; ء with ا; ؤ with و; ي ى ئ with ی; ك with ک; ة ۀ with ه.
        mapOf('أ' to 'ا', 'إ' to 'ا', 'ٱ' to 'ا', 'ء' to 'ا', 'ؤ' to 'و', 'ي' to 'ی', 'ى' to 'ی', 'ئ' to 'ی',
            'ك' to 'ک', 'ة' to 'ه', 'ۀ' to 'ه').forEach { (k, v) -> put(k, getValue(v)) }
    }

    /** Not part of the order: the half-space (ZWNJ), the tatweel and the short-vowel marks. */
    private fun ignored(ch: Char) = ch == '‌' || ch == 'ـ' || ch in 'ً'..'ٟ' || ch == 'ٰ'

    /** 0: starts with a Latin (or other non-Persian) letter, 1: with a Persian letter, 2: with no letter. */
    private fun group(name: String): Int {
        val first = name.trimStart().firstOrNull() ?: return 2
        return when { first in rank -> 1; first.isLetter() -> 0; else -> 2 }
    }

    /** A Persian name as alphabet ranks: a space before every letter (علی رضا before علیرضا), anything else after them. */
    private fun persianKey(name: String): IntArray = name.trim().filterNot(::ignored)
        .map { rank[it] ?: if (it.isWhitespace()) -1 else ALPHABET.length + it.code }.toIntArray()

    private fun compareKeys(a: IntArray, b: IntArray): Int {
        for (i in 0 until minOf(a.size, b.size)) if (a[i] != b[i]) return a[i].compareTo(b[i])
        return a.size.compareTo(b.size)
    }

    val comparator: Comparator<Contact> = Comparator { a, b ->
        val ga = group(a.name)
        val gb = group(b.name)
        if (ga != gb) return@Comparator ga.compareTo(gb)
        val byName = if (ga == 1) compareKeys(persianKey(a.name), persianKey(b.name)) else 0
        byName.takeIf { it != 0 }
            ?: collator.compare(a.name.trim(), b.name.trim()).takeIf { it != 0 }
            ?: a.id.compareTo(b.id)
    }

    fun sorted(contacts: List<Contact>): List<Contact> = contacts.sortedWith(comparator)
}
