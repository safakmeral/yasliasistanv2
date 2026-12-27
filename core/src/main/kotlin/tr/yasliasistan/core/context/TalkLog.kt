package tr.yasliasistan.core.context

import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.MessageChannel

/**
 * The last few things said and done, so that a short sentence can be understood from what went before it.
 * In memory only, forgotten [ttlMs] after the last one. What goes to the cloud from here is masked like every
 * command (names, numbers and message texts are hidden first).
 */
class TalkLog(private val clock: () -> Long, private val ttlMs: Long) {

    /** [done]: what the assistant answered or did, in its own words. */
    data class Exchange(val said: String, val done: String?) {
        override fun toString() = "Exchange(done=${done != null})"
    }

    private val list = ArrayDeque<Exchange>()
    private var at = 0L

    @Synchronized
    fun said(text: String) {
        expire()
        list.addLast(Exchange(text.substringBefore('\n').take(MAX_CHARS), null))
        while (list.size > MAX) list.removeFirst()
        at = clock()
    }

    /** Who was written to or called stays, the words of the message do not. */
    @Synchronized
    fun reword(decision: Decision) {
        val said = when (val a = (decision as? Decision.Act)?.action) {
            is Action.MessageContact -> "${a.contact.displayName} kişisine ${if (a.channel == MessageChannel.Sms) "mesaj" else "WhatsApp mesajı"} yaz"
            is Action.CallContact -> "${a.contact.displayName} kişisini ara"
            is Action.SendPhoto -> "${a.contact.displayName} kişisine WhatsApp'tan fotoğraf gönder"
            is DailyAction.CallNumber -> "bir numarayı ara"
            else -> return
        }
        val last = list.removeLastOrNull() ?: return
        list.addLast(last.copy(said = said))
    }

    /** What became of the last sentence. */
    @Synchronized
    fun done(text: String) {
        val last = list.removeLastOrNull() ?: return
        list.addLast(last.copy(done = text.take(MAX_CHARS)))
        at = clock()
    }

    /** Everything before the sentence being understood now, oldest first. */
    @Synchronized
    fun before(): List<Exchange> {
        expire()
        return list.dropLast(1)
    }

    @Synchronized
    fun clear() = list.clear()

    private fun expire() {
        if (list.isNotEmpty() && clock() - at > ttlMs) list.clear()
    }

    private companion object {
        const val MAX = 5
        const val MAX_CHARS = 160
    }
}
