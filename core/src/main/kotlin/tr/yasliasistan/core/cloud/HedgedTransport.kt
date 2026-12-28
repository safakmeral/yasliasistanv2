package tr.yasliasistan.core.cloud

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Most answers come within two seconds, but now and then one takes ten (measured 27.12.2026: the proxy waits for
 * a busy model, or the mobile connection stalls). When nothing came after [afterMs], the very same request is put
 * a second time and the first good answer is used; the user does not sit through the slow one. Nothing new
 * leaves the phone: it is the same masked text for the same purpose.
 */
class HedgedTransport(private val inner: CloudTransport, private val afterMs: Long = 3_500) : CloudTransport {

    private val waiting = java.util.concurrent.CopyOnWriteArrayList<LinkedBlockingQueue<TransportResult>>()

    /** The user said something else meanwhile: nobody waits for these answers any more. */
    fun giveUp() = waiting.forEach { q -> q.clear(); repeat(2) { q.offer(TransportResult.NetworkError) } }

    override fun post(url: String, bearer: String, jsonBody: String): TransportResult {
        val answers = LinkedBlockingQueue<TransportResult>()
        waiting += answers
        try {
            return firstGood(answers, url, bearer, jsonBody)
        } finally {
            waiting -= answers
        }
    }

    private fun firstGood(answers: LinkedBlockingQueue<TransportResult>, url: String, bearer: String, jsonBody: String): TransportResult {
        fun ask(name: String) = Thread({
            answers.offer(runCatching { inner.post(url, bearer, jsonBody) }.getOrDefault(TransportResult.NetworkError))
        }, name).apply { isDaemon = true }.start()

        ask("cloud-1")
        val first = answers.poll(afterMs, TimeUnit.MILLISECONDS)
        if (first != null) return first // good or bad: it was quick, the caller decides what to do about it
        ask("cloud-2")
        val one = answers.take()
        return if (isGood(one)) one else answers.take().let { if (isGood(it)) it else one }
    }

    private fun isGood(r: TransportResult) = r is TransportResult.Response && r.code in 200..299
}
