package app.tether.client.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * The Messages list's chips: automatic categories (Personal, Codes, Banking, Other) and the user's own folders.
 * Pure rules, no Android calls, so they are unit tested; [ChatSort] keeps the user's choices.
 */
enum class ChatCategory { PERSONAL, CODES, BANKING, OTHER }

/**
 * A folder the user made: the chats picked for it ([threads]) plus every chat of a kind: [contacts] (from a saved
 * contact), [others] (from a number or sender not in the contacts), [unread] (with unread texts).
 */
data class ChatFolder(val id: Long, val name: String, val threads: Set<Long> = emptySet(), val contacts: Boolean = false,
                      val others: Boolean = false, val unread: Boolean = false) {
    fun has(thread: Long, isContact: Boolean, unreadCount: Int): Boolean =
        thread in threads || (contacts && isContact) || (others && !isContact) || (unread && unreadCount > 0)

    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("threads", JSONArray(threads.toList()))
        .put("contacts", contacts).put("others", others).put("unread", unread)

    companion object {
        fun of(o: JSONObject) = ChatFolder(o.getLong("id"), o.optString("name"),
            o.optJSONArray("threads")?.let { a -> (0 until a.length()).mapTo(HashSet()) { a.getLong(it) } } ?: emptySet(),
            o.optBoolean("contacts"), o.optBoolean("others"), o.optBoolean("unread"))
    }
}

object ChatRules {
    /**
     * A sender that is a person's phone: at least 8 digits (with an optional +), nothing else. Carriers, banks and
     * services send from names ("MyBank") or short numbers ("3000", "98765").
     */
    fun personLike(address: String): Boolean {
        val a = address.filterNot { it == ' ' || it == '-' || it == '(' || it == ')' }
        return Regex("""\+?\d{8,15}""").matches(a)
    }

    private val code = Regex("""(?i)\b(code|otp|verification|verify|passcode|password|pin|2fa)\b|کد|رمز|یکبار|يکبار|تایید|تأیید""")
    /** 4–8 digits, Latin, Persian or Arabic, not part of an amount (1,200) or a date. */
    private val codeNumber = Regex("""(?<![0-9۰-۹٠-٩,./٬])[0-9۰-۹٠-٩]{4,8}(?![0-9۰-۹٠-٩,./٬])""")
    private val banking = Regex("""(?i)\b(bank|account|acct|balance|deposit|withdrawal|withdrawn|debit|credit|card|transaction|transfer|purchase|iban)\b|بانک|حساب|موجودی|مانده|واریز|برداشت|کارت|انتقال|خرید|ریال|تومان""")

    /** A one-time code text: says it is a code (any language here) and holds a 4–8 digit number. */
    fun isCode(body: String): Boolean = code.containsMatchIn(body) && codeNumber.containsMatchIn(body)

    /** A bank text: an account, a card, a balance or a payment. */
    fun isBanking(body: String): Boolean = banking.containsMatchIn(body)

    /**
     * The category of a chat: [PERSONAL][ChatCategory.PERSONAL] for a contact or a phone number that writes like a
     * person; for the rest, by what its latest texts ([bodies], newest first, the first 10 read) are: mostly about
     * money → Banking, else mostly codes → Codes; a named or short sender with neither → Other. A bank that sends both
     * codes and payments goes by the larger count (a tie: Banking).
     */
    fun classify(address: String, isContact: Boolean, bodies: List<String>): ChatCategory {
        if (isContact) return ChatCategory.PERSONAL
        val recent = bodies.take(10)
        val bank = recent.count(::isBanking)
        val codes = recent.count { isCode(it) && !isBanking(it) }
        val person = personLike(address)
        // A person's number needs most of its texts to be automatic before it leaves Personal.
        val need = if (person) (recent.size + 1) / 2 else 1
        return when {
            bank >= need && bank >= codes -> ChatCategory.BANKING
            codes >= need -> ChatCategory.CODES
            person -> ChatCategory.PERSONAL
            else -> ChatCategory.OTHER
        }
    }
}

/**
 * The user's choices for the Messages chips: a category set by hand for a chat ([moved], over the automatic one) and
 * the folders, kept as JSON by [save] (SharedPreferences in the app).
 */
class ChatSort(json: String?, private val save: (String) -> Unit) {
    var moved: Map<Long, ChatCategory> = emptyMap(); private set
    var folders: List<ChatFolder> = emptyList(); private set

    init {
        runCatching {
            val o = JSONObject(json ?: "{}")
            moved = o.optJSONObject("moved")?.let { m -> m.keys().asSequence().mapNotNull { k ->
                runCatching { k.toLong() to ChatCategory.valueOf(m.getString(k)) }.getOrNull() }.toMap() } ?: emptyMap()
            folders = o.optJSONArray("folders")?.let { a -> (0 until a.length()).map { ChatFolder.of(a.getJSONObject(it)) } } ?: emptyList()
        }
    }

    fun category(thread: Long, address: String, isContact: Boolean, bodies: () -> List<String>): ChatCategory =
        moved[thread] ?: ChatRules.classify(address, isContact, bodies())

    /** Moves [threads] to [to]; null: back to the automatic category. */
    fun move(threads: Collection<Long>, to: ChatCategory?) {
        moved = moved.toMutableMap().apply { threads.forEach { if (to == null) remove(it) else put(it, to) } }
        persist()
    }

    /** Adds (or replaces, by id) [f]. */
    fun put(f: ChatFolder) { folders = folders.filterNot { it.id == f.id } + f; persist() }
    fun remove(id: Long) { folders = folders.filterNot { it.id == id }; persist() }
    fun newId(): Long = (folders.maxOfOrNull { it.id } ?: 0) + 1

    /** Adds [threads] to folder [id], or takes them out when [on] is false. */
    fun setIn(id: Long, threads: Collection<Long>, on: Boolean) {
        val f = folders.firstOrNull { it.id == id } ?: return
        put(f.copy(threads = if (on) f.threads + threads else f.threads - threads.toSet()))
    }

    /** Forgets deleted chats, so their ids do not linger in the choices. */
    fun forget(threads: Collection<Long>) {
        val gone = threads.toSet()
        val m = moved.filterKeys { it !in gone }
        val f = folders.map { it.copy(threads = it.threads - gone) }
        if (m != moved || f != folders) { moved = m; folders = f; persist() }
    }

    private fun persist() {
        val m = JSONObject().apply { moved.forEach { (t, c) -> put(t.toString(), c.name) } }
        save(JSONObject().put("moved", m).put("folders", JSONArray(folders.map { it.toJson() })).toString())
    }
}
