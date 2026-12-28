package tr.yasliasistan.core.llm

import tr.yasliasistan.core.cloud.CloudClient
import tr.yasliasistan.core.cloud.CloudOutcome
import tr.yasliasistan.core.guide.PageReading
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.masking.AuditResult
import tr.yasliasistan.core.masking.CommandMaskResult
import tr.yasliasistan.core.masking.InputSource
import tr.yasliasistan.core.masking.MaskingSession
import tr.yasliasistan.core.masking.UnmaskResult

/**
 * "Dolar kaç lira": the user's own browser shows the search, and the cloud says in a sentence what stands there. Only the
 * masked question and the texts of that public result page go out ([PageReading.toAsk] leaves out the lines about the
 * user's account); they pass the same masking and audit as a command. null = no answer; the page stays on the screen.
 */
class PageAnswerAsker(private val client: CloudClient, private val newMasking: () -> MaskingSession) {

    fun answer(question: String, pageTexts: List<String>, now: java.time.LocalDateTime): String? {
        if (client.precheck() != null) return null
        val lines = PageReading.toAsk(pageTexts).flatMap(::pieces)
        if (lines.size < MIN_LINES) return null
        val masking = newMasking()
        try {
            fun masked(s: String) = (masking.maskCommand(s, InputSource.SPEECH) as? CommandMaskResult.Masked)?.text
            val command = masked(question) ?: return null
            val page = lines.mapNotNull(::masked)
            val request = (masking.audit(command, null, page) as? AuditResult.Passed)?.request ?: return null
            val answer = when (val o = client.generate(request, PromptExtras(pageAnswer = true, now = now))) {
                is CloudOutcome.Failed -> return null
                is CloudOutcome.Answer -> o.result
            }
            val reply = (ModelReplyParser.parse(answer) as? ParseResult.Ok)?.reply ?: return null
            val said = (reply as? ModelReply.Answer)?.text?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return (masking.unmask(said) as? UnmaskResult.Restored)?.text.also { SafeLog.event("PageAnswer", "lines=${lines.size} answered=${it != null}") }
        } finally {
            masking.clear()
        }
    }

    /** Long texts are masked in short pieces: a long narration would be hidden as a whole. */
    private fun pieces(line: String): List<String> = line.split(' ').chunked(PIECE_WORDS).map { it.joinToString(" ") }

    private companion object {
        const val MIN_LINES = 5
        const val PIECE_WORDS = 12
    }
}
