package app.tether.client.model

import app.tether.core.Sms

/**
 * What the Messages tab needs of every text, worked out once per list of texts instead of on every redraw: the texts
 * by conversation, each conversation's text folded for search ([Search.fold]) and its automatic category. Searching
 * folded every text of every conversation (two Unicode normalisations each) and sorted every conversation into its
 * category again on every letter typed, so the search slowed down with the number of texts on the phone.
 *
 * Kept while [ClientState.sms] is the same list (it is replaced, never changed in place, when texts change).
 */
class ChatIndex {
    private var source: List<Sms>? = null
    private var byThread: Map<Long, List<Sms>> = emptyMap()
    private val folded = HashMap<Long, String>()
    private val auto = HashMap<Long, Pair<Boolean, ChatCategory>>()

    /** This index for [sms]: rebuilt when the list of texts changed. */
    @Synchronized fun of(sms: List<Sms>): ChatIndex {
        if (sms !== source) { source = sms; byThread = sms.groupBy { it.thread }; folded.clear(); auto.clear() }
        return this
    }

    @Synchronized fun messages(thread: Long): List<Sms> = byThread[thread].orEmpty()

    /** The conversation's incoming texts, newest first (what its category goes by). */
    @Synchronized fun incomingNewestFirst(thread: Long): List<String> =
        messages(thread).filter { it.incoming }.sortedByDescending { it.date }.map { it.body }

    /** Whether a text of [thread] holds [foldedQuery] (already [Search.fold]ed; it has no line break, so it never spans two texts). */
    @Synchronized fun textHas(thread: Long, foldedQuery: String): Boolean =
        folded.getOrPut(thread) { messages(thread).joinToString("\n") { Search.fold(it.body) } }.contains(foldedQuery)

    /** The conversation's categories: those set by hand in [sort], else the automatic one (kept until the texts change). */
    @Synchronized fun categories(sort: ChatSort, thread: Long, address: String, isContact: Boolean): Set<ChatCategory> =
        sort.moved[thread] ?: setOf(auto[thread]?.takeIf { it.first == isContact }?.second
            ?: ChatRules.classify(address, isContact, incomingNewestFirst(thread)).also { auto[thread] = isContact to it })
}

/** Search inside one conversation: which texts hold what was typed, folded as everywhere else ([Search.fold]). */
class ThreadSearch {
    private val folded = HashMap<Long, String>()

    /** The ids of the texts of [msgs] (oldest first) that hold [query], oldest first; none for a blank query. */
    fun matches(msgs: List<Sms>, query: String): List<Long> {
        val q = Search.fold(query.trim())
        if (q.isEmpty()) return emptyList()
        return msgs.filter { m -> folded.getOrPut(m.id) { Search.fold(m.body) }.contains(q) }.map { it.id }
    }

    companion object {
        /**
         * Where [query] appears in [text] as written (case aside), to mark it in the bubble: start and end of each.
         * A text that matched only through folding (accents, Arabic letter forms) gets none: the whole bubble is lit.
         */
        fun spans(text: String, query: String): List<IntRange> {
            val q = query.trim()
            if (q.isEmpty()) return emptyList()
            val out = ArrayList<IntRange>()
            var i = text.indexOf(q, ignoreCase = true)
            while (i >= 0) { out.add(i until i + q.length); i = text.indexOf(q, i + q.length, ignoreCase = true) }
            return out
        }

        /** The match to show after [current] in [ids] (oldest first): [older] goes back in time; it wraps around. */
        fun step(ids: List<Long>, current: Long?, older: Boolean): Long? {
            if (ids.isEmpty()) return null
            val i = ids.indexOf(current)
            if (i < 0) return ids.last()
            return ids[(i + if (older) -1 else 1).mod(ids.size)]
        }
    }
}
