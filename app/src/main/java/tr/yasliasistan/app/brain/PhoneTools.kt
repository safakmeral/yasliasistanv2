package tr.yasliasistan.app.brain

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import tr.yasliasistan.app.session.DeviceActions
import tr.yasliasistan.app.session.DeviceResult
import tr.yasliasistan.core.brain.AgentResult
import tr.yasliasistan.core.brain.Lessons
import tr.yasliasistan.core.brain.LiveEvent
import tr.yasliasistan.core.brain.LiveWire
import tr.yasliasistan.core.brain.NameSearch
import tr.yasliasistan.core.brain.Notes
import tr.yasliasistan.core.brain.PrivateNumbers
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.MessageChannel
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.dialog.ConfirmationParser
import tr.yasliasistan.core.log.SafeLog
import tr.yasliasistan.core.contacts.ContactName
import tr.yasliasistan.core.risk.RiskClassifier

/**
 * What the live model can do with the phone. The model says what is wanted; whether a call or a message needs the
 * user's yes, and whether that yes was really said, is decided here. Main thread.
 */
internal class PhoneTools(private val phone: Phone, private val lessons: Lessons) {

    interface Phone {
        fun contacts(then: (List<ContactName>?) -> Unit)
        fun rules(sentence: String, then: (Decision?) -> Unit)
        fun apps(): List<InstalledApp>
        fun launch(app: InstalledApp): Boolean

        /** The name of the app in front; null = not known. */
        fun front(): String?

        /** Whether an ordinary app is in front and has a button with the very name [sentence] speaks of. */
        fun showsInApp(sentence: String, then: (Boolean) -> Unit)
        val devices: DeviceActions

        /** Starts a job on the screen; the one before gives way. [then] on the main thread. */
        fun onScreen(goal: String, notes: Notes, showOnly: Boolean, then: (AgentResult) -> Unit)
        fun screenNow(then: (String) -> Unit)

        /** News for the model about the job on the screen. */
        fun tell(text: String)

        /** The user's words of the last turn, and how many turns there were. */
        val heard: String
        val turns: Int
        fun later(ms: Long, does: () -> Unit)

        /** A job is done and shows: music and videos are as loud as before. */
        fun jobDone()
        fun close()
    }

    /** A call or message that waits for the user's yes, asked for in turn [at]. */
    private class Waiting(val at: Int, val yes: ((JsonObject) -> Unit) -> Unit)

    private var waiting: Waiting? = null
    private var known = emptyMap<String, ContactName>()
    private var question: Pair<Int, (String) -> Unit>? = null

    /** The last job of this talk that was called done, and the job whose number was not whole, with its turn. */
    private var done: String? = null
    private var doubted: Pair<String, Int>? = null

    /** With every result the model hears where the user is now: "bunu", "burada" and "aç" mean something there. */
    fun call(c: LiveEvent.Call, answer: (JsonObject) -> Unit) = answered(c) { r -> answer(phone.front()?.let { JsonObject(r + ("onde" to JsonPrimitive(it))) } ?: r) }

    private fun answered(c: LiveEvent.Call, answer: (JsonObject) -> Unit) {
        fun arg(name: String) = c.args[name]?.trim().orEmpty()
        when (c.name) {
            "kisi_bul" -> find(arg("ad"), answer)
            "ara" -> withPerson(arg("kisi"), answer) { p ->
                val how = arg("nasil").lowercase()
                val app = if ("whats" in how || "gor" in how || "gör" in how) whatsApp() else null
                ask("${p.displayName} aransın mı?", answer) { done -> run(Action.CallContact(p, app, video = "gor" in how || "gör" in how), done) }
            }
            "gonder" -> withPerson(arg("kisi"), answer) { p ->
                val app = if ("sms" in arg("uygulama").lowercase()) null else whatsApp()
                val channel = app?.let(MessageChannel::WhatsApp) ?: MessageChannel.Sms
                if (arg("metin").isEmpty()) answer(state("eksik", "Mesajın metnini sor"))
                else ask("${p.displayName} kişisine şu gitsin mi: ${arg("metin")}", answer) { done -> run(Action.MessageContact(p, channel, arg("metin")), done) }
            }
            "onayla" -> approve(arg("cevap"), answer)
            "hazir_is" -> ready(arg("komut"), answer)
            "ekranda_yap" -> onScreen(arg("hedef"), answer, showOnly = arg("tur").lowercase().startsWith("g"))
            "ekrana_cevap" -> question.let { q ->
                if (q == null) answer(state("bekleyen soru yok"))
                // The model likes to answer the question itself.
                else if (phone.turns <= q.first) answer(state("kullanıcı henüz cevap vermedi", "Soruyu kullanıcıya sor ve onun cevabını bekle"))
                else {
                    question = null
                    q.second(arg("cevap"))
                    answer(seen(state("iletildi", "Sonucu bildirimle gelir")))
                }
            }
            "ekrana_bak" -> phone.screenNow { answer(buildJsonObject { put("ekran", it) }) }
            "aklinda_tut" -> {
                lessons.remember(arg("ders"), instead = arg("eski"))
                answer(state("tamam"))
            }
            "kapan" -> {
                answer(state("kapandı"))
                phone.close()
            }
            else -> answer(state("böyle bir araç yok"))
        }
    }

    /** The job on the screen needs something from the user. Any answer comes through "ekrana_cevap". */
    fun ask(text: String, then: (String) -> Unit) {
        question = phone.turns to then
        phone.tell("[EKRAN İŞİ] kullanıcıya sor: $text")
    }

    fun say(text: String) = phone.tell("[EKRAN İŞİ] kullanıcıya söyle: $text")

    /** Like [ask], but only a yes said after the question counts. */
    fun askYes(text: String, then: (Boolean) -> Unit) {
        val at = phone.turns
        question = at to { said -> then(saidYes(at, said)) }
        phone.tell("[EKRAN İŞİ] kullanıcıya sor, evet ya da hayır desin: $text")
    }

    fun forget() {
        waiting = null
        question = null
        doubted = null
    }

    private fun saidYes(askedAt: Int, model: String): Boolean {
        val user = ConfirmationParser.parse(phone.heard)
        // The model may understand "e hadi" as a yes; a plain "hayır", or silence, is never one.
        return phone.turns > askedAt && user != ConfirmationParser.Answer.NO && model.trim().lowercase().startsWith("evet")
    }

    private fun find(name: String, answer: (JsonObject) -> Unit) = phone.contacts { all ->
        if (all == null) return@contacts answer(state("rehber izni yok", "Kullanıcı Levi uygulamasından rehber iznini vermeli"))
        val hits = NameSearch.find(name, all)
        known = known + hits.associate { "k${it.contact.id}" to it.contact }
        answer(buildJsonObject {
            putJsonArray("kisiler") {
                hits.forEach { h ->
                    addJsonObject {
                        put("kimlik", "k${h.contact.id}")
                        put("ad", h.contact.displayName)
                        put("yakinlik", if (h.closeness >= 1.0) "aynı ad" else if (h.closeness >= 0.8) "çok benziyor" else "biraz benziyor")
                    }
                }
            }
            if (hits.isEmpty()) put("durum", "rehberde yok; kullanıcıya söyle")
            else if (hits[0].closeness < 0.8) put("durum", "aynı ad yok, yalnız bunlar biraz benziyor; söylenen kişi bunlardan biri olamazsa rehberde olmadığını söyle")
        })
    }

    private fun withPerson(id: String, answer: (JsonObject) -> Unit, then: (ContactName) -> Unit) =
        known[id]?.let(then) ?: answer(state("kimlik bilinmiyor", "Önce kisi_bul aracını kullan"))

    private fun ask(text: String, answer: (JsonObject) -> Unit, yes: ((JsonObject) -> Unit) -> Unit) {
        waiting = Waiting(phone.turns, yes)
        answer(state("onay gerekli", "Kullanıcıya bir kez kısaca sor: $text Kabul edince onayla aracını çağır"))
    }

    private fun approve(said: String, answer: (JsonObject) -> Unit) {
        val w = waiting ?: return answer(state("bekleyen iş yok"))
        if (phone.turns <= w.at) return answer(state("kullanıcı henüz cevap vermedi", "Sor ve cevabını bekle"))
        waiting = null
        if (saidYes(w.at, said)) w.yes(answer) else answer(seen(state("yapılmadı")))
    }

    private fun ready(sentence: String, answer: (JsonObject) -> Unit) = phone.rules(sentence) { d ->
        when (d) {
            is Decision.Act -> {
                val a = d.action
                val reaches = a is Action.CallContact || a is Action.MessageContact || a is Action.SendPhoto || a is DailyAction.CallNumber || a == DailyAction.Emergency
                when {
                    a is DailyAction.LookUp || a is DailyAction.Teach -> onScreen(sentence, answer)
                    // "Güncellemeleri aç" in WhatsApp is the tab the user sees, not a page of the phone's settings.
                    opensPlace(a) -> phone.showsInApp(sentence) { here -> if (here) onScreen(sentence, answer) else run(a, answer, orElse = sentence) }
                    reaches || RiskClassifier.DEFAULT.assess(a).needsConfirmation -> ask(d.readback ?: sentence, answer) { done -> run(a, done) }
                    else -> run(a, answer, orElse = sentence)
                }
            }
            is Decision.Say -> answer(buildJsonObject { put("sonuc", d.text) })
            is Decision.Ask -> answer(state("eksik bilgi", d.text))
            is Decision.Choose -> answer(buildJsonObject {
                put("durum", "birden çok seçenek; uygun olanı seçip tam adıyla yeniden iste")
                putJsonArray("secenekler") { d.options.forEach { add(it.spokenName) } }
            })
            // The phone has no way of its own: the job is done on the screen, nobody is asked to say it differently.
            else -> onScreen(sentence, answer)
        }
    }

    /** Pages of the phone itself; an app may have one of the same name. */
    private fun opensPlace(a: Action) = when (a) {
        is Action.OpenSystemScreen, is DailyAction.OpenPage, is DailyAction.OpenThing, is DailyAction.ShowPhotos,
        DailyAction.ShowCalls, DailyAction.ShowDownloads, DailyAction.ShowAlarms, DailyAction.Move(PhoneMove.NOTIFICATIONS) -> true
        else -> false
    }

    private fun run(a: Action, answer: (JsonObject) -> Unit, orElse: String? = null) {
        if (a is Action.OpenApp) {
            val ok = phone.launch(a.app)
            if (ok) phone.jobDone()
            return answer(if (ok) seen(state("açıldı")) else state("açılamadı"))
        }
        try {
            phone.devices.runAsync(a) { r ->
                when (r) {
                    is DeviceResult.Done -> {
                        phone.jobDone()
                        answer(buildJsonObject { put("durum", "yapıldı"); put("sonuc", r.text) }.let { if (shows(a)) seen(it) else it })
                    }
                    is DeviceResult.Failed -> if (orElse != null && !r.final) onScreen(orElse, answer) else answer(state("yapılamadı", r.text ?: ""))
                }
            }
        } catch (e: RuntimeException) {
            SafeLog.event(TAG, "job failed: ${e.javaClass.simpleName}", SafeLog.Level.ERROR)
            answer(state("yapılamadı"))
        }
    }

    /** The user sees or hears that it is done; an alarm or a note, or an answer in words, has to be told. */
    private fun shows(a: Action) = when (a) {
        is Action.AdjustVolume, is Action.OpenSystemScreen, is DailyAction.Torch, is DailyAction.SetVolumeLevel,
        is DailyAction.ScrollPage, is DailyAction.Play, is DailyAction.PressMedia, is DailyAction.Move, is DailyAction.Press,
        is DailyAction.OpenNth, is DailyAction.OpenSite, is DailyAction.OpenCamera, is DailyAction.OpenThing, is DailyAction.Search,
        is DailyAction.SetPlayer, is DailyAction.ShowPhotos, DailyAction.ShowAlarms, DailyAction.ShowCalls, DailyAction.ShowDownloads -> true
        else -> false
    }

    private fun onScreen(goal: String, answer: (JsonObject) -> Unit, showOnly: Boolean = false) {
        question = null
        // People stop between the parts of a number; the model would type each part as if it were the whole.
        val part = PrivateNumbers.misheard(goal)
        val before = doubted
        if (part != null && (before?.first != goal || phone.turns <= before.second)) {
            doubted = goal to phone.turns
            val wait = state("numara tam değil: yalnız $part rakam duydun", "Hiçbir rakam ekleme. Kullanıcı numarayı parça parça söylüyor: sus ve bekle, yeni parça gelince öncekilerin sonuna ekleyip aracı yeniden çağır")
            // Our own voice would cover the next part: a question comes only when there is none.
            val at = phone.turns
            if (before?.first != goal) phone.later(PART_MS) { if (phone.turns == at && doubted?.first == goal) phone.tell("[EKRAN İŞİ] kullanıcıya sor: numaranın devamı nedir?") }
            return answer(seen(wait))
        }
        // Asked for again right after it was done: it was not what the user meant.
        done?.takeIf { lessons.same(it, goal) }?.let(lessons::wrong)
        done = null
        val began = android.os.SystemClock.elapsedRealtime()
        val still = !showOnly && !phone.devices.playing()
        phone.onScreen(goal, lessons.notesFor(goal), showOnly) { r ->
            SafeLog.event(TAG, "screen job ${r.javaClass.simpleName} in ${android.os.SystemClock.elapsedRealtime() - began} ms")
            question = null
            when (r) {
                is AgentResult.Done -> {
                    lessons.worked(r.goal, r.way)
                    done = goal
                    phone.jobDone()
                    // It began to play because of this job: then it is meant to be heard.
                    if (still) phone.later(PLAYS_MS) { if (phone.devices.playing()) phone.devices.letHear() }
                    // Nothing to tell: the user sees it, and the talk closes by itself.
                    if (r.text.isNotBlank()) phone.tell("[EKRAN İŞİ] bitti: ${r.text}")
                }
                is AgentResult.Failed -> {
                    if (r.lost) lessons.wrong(goal)
                    phone.tell("[EKRAN İŞİ] olmadı: ${r.text}")
                }
                AgentResult.Stopped -> Unit
            }
        }
        answer(seen(state("başladı", "Sonucu bildirimle gelecek")))
    }

    private fun whatsApp() = phone.apps().firstOrNull { it.packageName == "com.whatsapp" } ?: phone.apps().firstOrNull { it.packageName == "com.whatsapp.w4b" }

    /** Told to the model, but it is not asked to speak because of it. (Asked in words to be silent, it did the job again.) */
    private fun seen(result: JsonObject) = JsonObject(result + (LiveWire.QUIETLY to JsonPrimitive(true)))

    private fun state(what: String, more: String = "") = buildJsonObject {
        put("durum", what)
        if (more.isNotEmpty()) put("bilgi", more)
    }

    private companion object {
        const val TAG = "PhoneTools"
        const val PART_MS = 4_000L
        const val PLAYS_MS = 1_500L
    }
}
