package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.contacts.ContactChoice
import tr.yasliasistan.core.contacts.ContactFinder
import tr.yasliasistan.core.contacts.ContactLookup
import tr.yasliasistan.core.contacts.ContactMatch
import tr.yasliasistan.core.contacts.ContactWords
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledAppsSource
import tr.yasliasistan.core.decision.MessageChannel
import tr.yasliasistan.core.decision.rules.AppNameMatcher
import tr.yasliasistan.core.decision.rules.OpenAppRule
import tr.yasliasistan.core.dialog.ConfirmationParser
import tr.yasliasistan.core.masking.ContactName

/**
 * Rule-based clarification (PLAN G-37; FG-06, FG-100..FG-102, DEG-31). Fills the slots of a
 * known command with on-device data (address book, launcher apps) and answers with one of:
 * - [Result.Resolved] with [Decision.Act]: everything is known; no question at all,
 * - [Result.Resolved] with [Decision.Ask]: exactly one question, only when the device data leaves a
 *   real choice or a slot is truly missing (a single contact match is never asked about),
 * - [Result.Resolved] with [Decision.Say]: a final sentence (app not installed, still not found),
 * - [Result.Unresolved]: the rules cannot handle it; the next layer (recipes, language model G-38) decides.
 *
 * Every turn asks one thing (FG-06). An answer may open the next question (which person, which app, what
 * to write); a name that is not found is asked again [MAX_TRIES] times, then [ClarifyPhrases.stillNotFound].
 * Rules never send anything off the device; contact data stays in memory (NFG-46).
 */
class ClarificationEngine(
    private val contacts: ContactFinder,
    private val apps: InstalledAppsSource,
    private val phrases: ClarifyPhrases,
    /** B2: ask "Ne yazmamı istersiniz?" when the person and the app are known but no text was said. */
    private val askText: Boolean = false,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** The call or message whose person or text is still missing: a bare name said a little later goes on with it. */
    private var unfinished: PersonIntent? = null
    private var unfinishedAt = 0L

    private val insideSocialApp = Regex("^(instagram|facebook|messenger|twitter|tiktok|telegram|snapchat|tinder|linkedin|discord)['’ ]?(da|de|ta|te)\\b", RegexOption.IGNORE_CASE)

    private fun ask(intent: PersonIntent, text: String, candidates: Int, answer: (Command) -> Decision?): Decision {
        unfinished = intent
        unfinishedAt = clock()
        return Decision.Ask(text, answer, candidates)
    }

    sealed interface Result {
        data class Resolved(val decision: Decision) : Result

        /** "Çözemedim": hand the command to the next layer. */
        data object Unresolved : Result
    }

    fun clarify(command: Command): Result {
        val tokens = command.tokens
        // "Fotoğraflarda köpek ara", "sayfada fiyat ara": looked for on the phone, nobody is called.
        if (tokens.any { it in setOf("fotograflarda", "fotograflarimda", "resimlerde", "galeride", "sayfada", "dosyalarda", "notlarda", "ayarlarda") }) return Result.Unresolved
        // "Instagram'da mesajlarıma bak": inside that app, not a text message to somebody.
        // "Bu resmi Google'da ara": no person's name begins with a picture.
        if (tokens.any(CommandWords::isPhotoNoun) && tokens.any { it == "google" || it == "internette" }) return Result.Unresolved
        if (insideSocialApp.containsMatchIn(command.raw.trim())) return Result.Unresolved
        personDeed(command)?.let { return it }
        dictated(command)?.let { return forPerson(it) }
        when (val person = PersonIntent.parse(tokens)) {
            null -> Unit
            PersonIntent.UNSUPPORTED -> return Result.Unresolved
            // "Play Store'da sudoku ara" looks for something inside an app; nobody is called.
            else -> if (person.kind == PersonIntent.Kind.CALL && tr.yasliasistan.core.llm.InAppSearch.isInsideAnApp(command.raw, apps.launchableApps())) return Result.Unresolved else return forPerson(person)
        }
        SettingsIntents.decide(tokens, apps, phrases)?.let { return Result.Resolved(it) }
        return withoutVerb(command) ?: Result.Unresolved
    }

    /**
     * Only a part of the sentence was heard or said: "Helenim'e merhaba", "WhatsApp'tan Helenim'e", "Ozan".
     * Never acts by itself: a message is always read back, a bare name is asked about.
     */
    private fun withoutVerb(command: Command): Result? {
        if (!contacts.hasPermission()) return null
        val tokens = command.tokens
        if (tokens.isEmpty() || tokens.size > MAX_BARE_WORDS || tokens.any { it in questionWords || it.startsWith("kac") || OpenAppRule.isOpenVerb(it) }) return null
        MessageWords.splitBare(command.raw, contacts::isNameWord, ::known)?.let { split ->
            return forPerson(PersonIntent(PersonIntent.Kind.MESSAGE, split.person, PersonIntent.channelOf(tokens), text = split.text))
        }
        val whatsApp = tokens.any(CommandWords::isWhatsApp)
        val name = PersonIntent.personWords(tokens)
        if (name.isEmpty() || name.size > 3 || !known(name)) return null
        if (whatsApp) return forPerson(PersonIntent(PersonIntent.Kind.MESSAGE, name, PersonIntent.channelOf(tokens)))
        val label = tr.yasliasistan.core.text.TurkishText.tokens(command.raw)
        if (apps.launchableApps().any { tr.yasliasistan.core.text.TurkishText.tokens(it.label) == label }) return null
        val open = unfinished?.takeIf { clock() - unfinishedAt < UNFINISHED_MS }
        if (open != null) return forPerson(PersonIntent(open.kind, name, open.channel, open.guide, open.text, open.video, open.speaker))
        val match = (contacts.find(name.joinToString(" ")) as? ContactLookup.Matched)?.match
        val who = (match as? ContactMatch.One)?.contact?.displayName ?: return forPerson(PersonIntent(PersonIntent.Kind.CALL, name, ChannelRequest.ANY))
        return Result.Resolved(Decision.Ask(DailyTexts.callOrMessage(who), { answerCallOrMessage(it, name) }, 2))
    }

    private fun known(name: List<String>): Boolean =
        (contacts.find(name.joinToString(" ")) as? ContactLookup.Matched)?.match.let { it != null && it != ContactMatch.None } && !hasExtraWords(name)

    private fun answerCallOrMessage(answer: Command, name: List<String>): Decision? {
        rejectedOrNew(answer)?.let { return it.decision }
        val t = answer.tokens
        val kind = when {
            t.any { CommandWords.isMessageVerb(it) || CommandWords.isMessageNoun(it) || CommandWords.isWhatsApp(it) || CommandWords.isSms(it) || it.startsWith("yaz") } -> PersonIntent.Kind.MESSAGE
            t.any { CommandWords.isCallVerb(it) || it.startsWith("ara") } || ConfirmationParser.parse(answer.raw) != ConfirmationParser.Answer.UNCLEAR -> PersonIntent.Kind.CALL
            else -> return null
        }
        return (forPerson(PersonIntent(kind, name, PersonIntent.channelOf(t))) as? Result.Resolved)?.decision
    }

    // --- Call / message ---

    /** "Ayşe'ye geç kalacağım diye mesaj at": the person and the text, each in its place (B2). */
    private fun dictated(command: Command): PersonIntent? {
        if (!contacts.hasPermission()) return null
        // "Ayşe'ye merhaba yaz": no messaging word, but a saved person and a text.
        if (!MessageWords.isToPerson(command.raw) && !MessageWords.endsWithWrite(command.raw) && !MessageWords.isWordToPass(command.tokens)) return null
        val parsed = PersonIntent.parse(command.tokens)
        if (parsed != null && parsed.kind == PersonIntent.Kind.PHOTO) return null
        val split = MessageWords.split(command.raw, ::known) ?: return null
        // "Instagram'a hikaye at": the app is meant, not somebody of that name.
        if (!known(split.person) && AppNameMatcher.match(split.person.joinToString(""), apps.launchableApps()).exact) return null
        val channel = PersonIntent.channelOf(command.tokens.take(split.person.size + 3) + command.tokens.takeLast(5))
        return PersonIntent(PersonIntent.Kind.MESSAGE, split.person, channel, text = split.text)
    }

    private fun forPerson(intent: PersonIntent): Result {
        if (!contacts.hasPermission()) return Result.Resolved(askPermission())
        if (intent.channel.isWhatsApp && whatsApps().isEmpty()) {
            return Result.Resolved(Decision.Say(phrases.appNotInstalled(WHATSAPP_LABEL)))
        }
        if (intent.personTokens.isEmpty()) return Result.Resolved(askWhom(intent))
        if (hasExtraWords(intent.personTokens)) return Result.Unresolved // e.g. a message text: language model
        val match = when (val lookup = contacts.find(intent.personTokens.joinToString(" "))) {
            ContactLookup.NoPermission -> return Result.Resolved(askPermission())
            is ContactLookup.Matched -> lookup.match
        }
        return Result.Resolved(decide(intent, match, intent.personTokens, tries = 0))
    }

    private fun decide(intent: PersonIntent, match: ContactMatch, words: List<String>, tries: Int): Decision = when (match) {
        is ContactMatch.One -> act(intent, match.contact, match.exact)
        is ContactMatch.Several -> askWhich(intent, match.options, tries)
        is ContactMatch.TooMany ->
            if (tries > MAX_TRIES) Decision.Say(phrases.stillNotFound())
            else ask(intent, phrases.tooManyContacts(match.count), match.count) { answerName(it, intent, words, tries + 1) }
        ContactMatch.None ->
            if (tries > MAX_TRIES) Decision.Say(phrases.stillNotFound())
            else ask(intent, phrases.contactNotFound(), 0) { answerName(it, intent, emptyList(), tries + 1) }
    }

    private fun askWhich(intent: PersonIntent, options: List<ContactName>, tries: Int): Decision =
        ask(intent, phrases.chooseContact(options.map { it.displayName }), options.size) { answerPick(it, intent, options, tries) }

    /** Words that match no saved name and are no kinship word, next to words that do: not a bare name. */
    private fun hasExtraWords(tokens: List<String>): Boolean {
        val unknown = tokens.count { token ->
            !ContactWords.isKinship(token) &&
                (contacts.find(token) as? ContactLookup.Matched)?.match == ContactMatch.None
        }
        return unknown in 1 until tokens.size
    }

    private fun askWhom(intent: PersonIntent): Decision {
        val text = when (intent.kind) {
            PersonIntent.Kind.CALL -> phrases.askWhomToCall()
            PersonIntent.Kind.MESSAGE -> phrases.askWhomToMessage()
            PersonIntent.Kind.PHOTO -> phrases.askWhomToSendPhoto()
        }
        return ask(intent, text, 0) { answerName(it, intent, emptyList(), tries = 0) }
    }

    private fun askPermission() = Decision.Act(
        Action.RequestContactsPermission,
        certain = true,
        readback = phrases.confirmContactsPermission(),
        announcement = phrases.openingContactsPermission(),
    )

    /** "Ayşe'ye konumumu gönder", "Mehmet'in numarası ne": more than one person or no message, so it is read before the messages. */
    private fun personDeed(command: Command): Result? {
        val said = PersonDeeds.parse(command) ?: return null
        val other = said.other?.let { (contacts.find(it.joinToString(" ")) as? ContactLookup.Matched)?.match as? ContactMatch.One ?: return Result.Resolved(Decision.Say(phrases.stillNotFound())) }
        if (said.person.isNotEmpty() && contacts.hasPermission() && hasExtraWords(said.person)) return null
        return forPerson(PersonIntent(PersonIntent.Kind.MESSAGE, said.person, PersonIntent.channelOf(command.tokens), deed = said.deed, other = other?.contact))
    }

    private fun act(intent: PersonIntent, contact: ContactName, exact: Boolean): Decision {
        val name = contact.displayName
        unfinished = null
        intent.deed?.let { deed ->
            val whatsApp = whatsApps().firstOrNull()?.let(MessageChannel::WhatsApp)
            val channel = when (deed) {
                tr.yasliasistan.core.decision.PersonDeed.SAY_NUMBER, tr.yasliasistan.core.decision.PersonDeed.SHOW_CARD -> null
                // A place on the map is something only WhatsApp sends.
                tr.yasliasistan.core.decision.PersonDeed.SEND_LOCATION, tr.yasliasistan.core.decision.PersonDeed.SEND_LIVE_LOCATION -> whatsApp ?: return Decision.Say(phrases.appNotInstalled(WHATSAPP_LABEL))
                else -> if (intent.channel == ChannelRequest.SMS) MessageChannel.Sms else whatsApp ?: MessageChannel.Sms
            }
            val a = tr.yasliasistan.core.decision.DailyAction.WithPerson(deed, contact, channel, intent.other)
            return Decision.Act(a, certain = exact, readback = DailyTexts.confirmWithPerson(a, channel?.let(::labelOf)), announcement = DailyTexts.withPerson(a))
        }
        if (intent.kind == PersonIntent.Kind.CALL && intent.channel.isWhatsApp) {
            val app = (channelOptions(intent.channel).firstOrNull() as? MessageChannel.WhatsApp)?.app ?: return Decision.Say(phrases.appNotInstalled(WHATSAPP_LABEL))
            return Decision.Act(
                Action.CallContact(contact, app, intent.video),
                certain = exact,
                readback = DailyTexts.confirmAppCall(name, app.label, intent.video, exact),
                announcement = DailyTexts.appCalling(name, intent.video),
            )
        }
        if (intent.kind == PersonIntent.Kind.CALL) {
            return Decision.Act(
                Action.CallContact(contact, speaker = intent.speaker),
                certain = exact,
                readback = (if (intent.speaker) "Hoparlörden. " else "") + if (exact) phrases.confirmCall(name) else phrases.confirmCallInexact(name),
                announcement = phrases.callingAnnouncement(name),
            )
        }
        if (intent.kind == PersonIntent.Kind.PHOTO) {
            val app = whatsApps().firstOrNull() ?: return Decision.Say(phrases.appNotInstalled(WHATSAPP_LABEL))
            return Decision.Act(
                Action.SendPhoto(contact, app, guide = intent.guide),
                certain = exact,
                readback = when {
                    intent.guide -> phrases.confirmPhotoGuide(name)
                    exact -> phrases.confirmPhoto(name)
                    else -> phrases.confirmPhotoInexact(name)
                },
                announcement = phrases.photoAnnouncement(name),
            )
        }
        val options = channelOptions(intent.channel)
        if (options.size > 1) {
            return Decision.Ask(
                phrases.chooseMessageApp(options.map(::labelOf)),
                { answerChannel(it, contact, exact, options, intent.text) },
                options.size,
            )
        }
        return write(contact, exact, options.singleOrNull() ?: MessageChannel.Sms, intent.text)
    }

    /** The text is asked for when it was not said: the user never has to type it. */
    private fun write(contact: ContactName, exact: Boolean, channel: MessageChannel, text: String?): Decision =
        if (askText && text == null) Decision.Ask(DailyTexts.askMessageText(), { answerText(it, contact, exact, channel) }, 0)
        else message(contact, exact, channel, text)

    private fun message(contact: ContactName, exact: Boolean, channel: MessageChannel, text: String? = null): Decision {
        val name = contact.displayName
        val app = labelOf(channel)
        return Decision.Act(
            Action.MessageContact(contact, channel, text),
            certain = exact,
            readback = if (text != null) {
                if (exact) DailyTexts.confirmMessageText(name, app, text) else DailyTexts.confirmMessageTextInexact(name, app, text)
            } else if (exact) phrases.confirmMessage(name, app) else phrases.confirmMessageInexact(name, app),
            announcement = phrases.messageAnnouncement(name),
        )
    }

    private fun whatsApps() = apps.launchableApps()
        .filter { it.packageName == WHATSAPP_PACKAGE || it.packageName == WHATSAPP_BUSINESS_PACKAGE }
        .distinctBy { it.packageName }
        .sortedBy { if (it.packageName == WHATSAPP_PACKAGE) 0 else 1 }

    private fun channelOptions(request: ChannelRequest): List<MessageChannel> = when (request) {
        ChannelRequest.SMS -> listOf(MessageChannel.Sms)
        ChannelRequest.WHATSAPP -> listOfNotNull(whatsApps().firstOrNull()?.let(MessageChannel::WhatsApp))
        ChannelRequest.WHATSAPP_BUSINESS -> {
            val all = whatsApps()
            listOf(MessageChannel.WhatsApp(all.firstOrNull { it.packageName == WHATSAPP_BUSINESS_PACKAGE } ?: all.first()))
        }
        ChannelRequest.ANY -> listOf(MessageChannel.Sms) + whatsApps().map(MessageChannel::WhatsApp)
    }

    private fun labelOf(channel: MessageChannel) = when (channel) {
        MessageChannel.Sms -> phrases.smsLabel()
        is MessageChannel.WhatsApp -> channel.app.label
    }

    // --- Answers ---

    private fun answerName(answer: Command, intent: PersonIntent, earlier: List<String>, tries: Int): Decision? {
        rejectedOrNew(answer)?.let { return it.decision }
        val words = earlier + PersonIntent.personWords(answer.tokens)
        if (words.isEmpty()) return decide(intent, ContactMatch.None, words, tries)
        return when (val lookup = contacts.find(words.joinToString(" "))) {
            ContactLookup.NoPermission -> askPermission()
            is ContactLookup.Matched -> decide(intent, lookup.match, words, tries)
        }
    }

    private fun answerPick(answer: Command, intent: PersonIntent, options: List<ContactName>, tries: Int): Decision? =
        when (val r = ContactChoice.resolve(answer.raw, options)) {
            is ContactChoice.Result.Picked -> act(intent, r.contact, exact = true)
            ContactChoice.Result.Rejected -> Decision.Say(phrases.cancelled())
            ContactChoice.Result.NotAnAnswer ->
                when {
                    isNewCommand(answer) -> null
                    tries >= MAX_TRIES -> Decision.Say(phrases.stillNotFound())
                    else -> {
                        // Another saved person may have been named instead of one of the options.
                        val other = (contacts.find(PersonIntent.personWords(answer.tokens).joinToString(" ")) as? ContactLookup.Matched)?.match
                        if (other is ContactMatch.One && other.contact !in options) act(intent, other.contact, other.exact)
                        else askWhich(intent, options, tries + 1)
                    }
                }
        }

    private fun answerChannel(answer: Command, contact: ContactName, exact: Boolean, options: List<MessageChannel>, text: String?): Decision? {
        rejectedOrNew(answer)?.let { return it.decision }
        val tokens = answer.tokens
        val whatsApps = options.filterIsInstance<MessageChannel.WhatsApp>()
        val picked = when {
            tokens.any(CommandWords::isWhatsApp) -> {
                val business = tokens.any(CommandWords::isBusiness)
                whatsApps.firstOrNull { (it.app.packageName == WHATSAPP_BUSINESS_PACKAGE) == business } ?: whatsApps.firstOrNull()
            }
            tokens.any { CommandWords.isSms(it) || CommandWords.isMessageNoun(it) || it == "normal" } -> MessageChannel.Sms
            else -> ordinal(tokens)?.let(options::getOrNull)
        } ?: return null
        return write(contact, exact, picked, text)
    }

    /** The answer is the message itself, whatever words it holds; only a plain "no" stops it. */
    private fun answerText(answer: Command, contact: ContactName, exact: Boolean, channel: MessageChannel): Decision? {
        val short = answer.tokens.size <= 2
        if (short && ConfirmationParser.parse(answer.raw) == ConfirmationParser.Answer.NO) return Decision.Say(phrases.cancelled())
        val text = MessageWords.answerText(answer.raw).take(MAX_TEXT)
        return if (text.isEmpty()) null else message(contact, exact, channel, text)
    }

    private class Early(val decision: Decision?)

    /** "Hayır" ends the task; a whole new command (with its own verb) is handled as such (null decision). */
    private fun rejectedOrNew(answer: Command): Early? = when {
        ConfirmationParser.parse(answer.raw) == ConfirmationParser.Answer.NO -> Early(Decision.Say(phrases.cancelled()))
        isNewCommand(answer) -> Early(null)
        else -> null
    }

    private fun isNewCommand(answer: Command): Boolean {
        val parsed = PersonIntent.parse(answer.tokens)
        return (parsed != null && (parsed == PersonIntent.UNSUPPORTED || parsed.personTokens.isNotEmpty())) ||
            SettingsIntents.isSettingsCommand(answer.tokens) ||
            answer.tokens.any(OpenAppRule::isOpenVerb)
    }

    private fun ordinal(tokens: List<String>): Int? = tokens.firstNotNullOfOrNull { t ->
        when {
            t.startsWith("birinci") || t.startsWith("ilk") -> 0
            t.startsWith("ikinci") -> 1
            t.startsWith("ucuncu") -> 2
            else -> null
        }
    }

    internal companion object {
        const val MAX_TEXT = 500

        /** How often a name that was not found is asked again. */
        const val MAX_TRIES = 1
        const val MAX_BARE_WORDS = 14
        const val UNFINISHED_MS = 120_000L
        private val questionWords = setOf("ne", "neden", "nasil", "nerede", "kim", "kac", "hangi", "nedir", "mi", "mu")
        const val WHATSAPP_PACKAGE = "com.whatsapp"
        const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
        const val WHATSAPP_LABEL = "WhatsApp"
    }
}
