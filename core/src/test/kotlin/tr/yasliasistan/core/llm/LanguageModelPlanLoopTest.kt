package tr.yasliasistan.core.llm

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.HandOverReason
import tr.yasliasistan.core.action.RefusalReason
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepProblem
import tr.yasliasistan.core.action.TaskOutcome
import tr.yasliasistan.core.action.TaskStep
import tr.yasliasistan.core.cloud.CloudClient
import tr.yasliasistan.core.cloud.CloudFixtures
import tr.yasliasistan.core.cloud.FakeTransport
import tr.yasliasistan.core.cloud.SwitchGate
import tr.yasliasistan.core.cloud.TransportResult
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.AppFix
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.DecisionEngine
import tr.yasliasistan.core.decision.DecisionSource
import tr.yasliasistan.core.decision.Rule
import tr.yasliasistan.core.decision.RuleLayer
import tr.yasliasistan.core.masking.MaskingSession
import tr.yasliasistan.core.risk.Risk
import tr.yasliasistan.core.risk.RiskClassifier
import tr.yasliasistan.core.risk.StepConfirmRequest
import tr.yasliasistan.core.risk.StepConfirmer
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.screen.TextKind

/** G-38: planning loop with a fake language model (fake HTTP) and a fake "Sen yap" executor. */
class LanguageModelPlanLoopTest {

    private val gate = SwitchGate()
    private var snapshot: ScreenSnapshot? = CloudFixtures.settingsHome
    private val asked = mutableListOf<StepConfirmRequest>()

    private object Phrases : LlmPhrases {
        override fun noConsent() = "IZIN_YOK"
        override fun notConfigured() = "KURULU_DEGIL"
        override fun quotaExhausted() = "DOLU"
        override fun unavailable() = "ULASAMADIM"
        override fun unauthorized() = "KOD"
        override fun privateData() = "GIZLI"
        override fun notUnderstood() = "ANLAMADIM"
        override fun planNotRunnable() = "PLAN_YOK"
        override fun unsurePlan(readback: String) = "EMIN_DEGILIM:$readback"
        override fun planDeclined() = "YAPMADIM"
        override fun confirmPlan(readback: String) = "ONAY:$readback"
        override fun planDone() = "BITTI"
        override fun planStopped() = "DURDUM"
        override fun planBudgetExceeded() = "BUTCE"
        override fun pageHandedOver(after: String?) = "SIZDE"
    }

    /** Records every run; [outcome] answers run n (1-based) and may change the screen. */
    private class FakeExecutor(private val outcome: (Int) -> TaskOutcome) : PlanExecutor {
        val runs = mutableListOf<Pair<List<TaskStep>, Int>>()
        override fun run(steps: List<TaskStep>, budget: Int): TaskOutcome {
            runs += steps to budget
            return outcome(runs.size)
        }
    }

    private fun layer(
        transport: FakeTransport,
        executor: PlanExecutor,
        confirmer: StepConfirmer = StepConfirmer { asked += it; false },
        budget: Int = 10,
        replans: Int = 3,
        onLook: () -> Unit = {},
    ) = LanguageModelLayer(
        client = CloudClient(gate, { CloudFixtures.config }, transport),
        phrases = Phrases,
        newMasking = { MaskingSession(CloudFixtures.contacts) },
        screen = { onLook(); snapshot },
        scope = { CloudFixtures.scope },
        installedApps = { CloudFixtures.apps },
        executor = executor,
        confirmer = confirmer,
        stepBudget = budget,
        maxReplans = replans,
        clock = { now },
    )

    private var now = 0L

    private fun userText(t: FakeTransport, i: Int) = (t.requests[i].body["user"] as JsonPrimitive).content

    private fun actionOf(step: TaskStep) = step.planner.plan(ScreenSnapshot.EMPTY)

    private val fresh = CloudFixtures.screen(CloudFixtures.el(1, "Parlaklık"), CloudFixtures.el(2, "Yazı boyutu"))

    /** The user went to another app. */
    private val elsewhere = tr.yasliasistan.core.action.ActionFixtures.screen(
        tr.yasliasistan.core.action.ActionFixtures.el(1, "Oyna", tr.yasliasistan.core.screen.Bounds(0, 0, 100, 100), pkg = "org.example.game"), pkg = "org.example.game",
    )

    private fun completed() = TaskOutcome.Completed(1, snapshot)
    private fun mismatch(problem: StepProblem, done: Int = 0) = TaskOutcome.NeedsUser(problem, false, done, "SORU", snapshot)

    private companion object {
        const val DONE_STEP =
            """{"eylem":"done","oge":null,"yon":null,"uzunluk":null,"metin":null,"uygulama":null,"bekleme_ms":null,"neden":null,"beklenen_durum":"Bitti"}"""
        const val TAP_2 =
            """{"eylem":"tap","oge":2,"yon":null,"uzunluk":null,"metin":null,"uygulama":null,"bekleme_ms":null,"neden":null,"beklenen_durum":"Açıldı"}"""

        val TAP_1 = TAP_2.replace("\"oge\":2", "\"oge\":1")
        const val SCROLL =
            """{"eylem":"scroll","oge":null,"yon":"down","uzunluk":"medium","metin":null,"uygulama":null,"bekleme_ms":null,"neden":null,"beklenen_durum":"Liste kaydı"}"""

        fun plan(vararg steps: String, sure: Boolean = true) =
            """{"geri_okuma":"Yazı boyutunu açayım.","netlestirme_sorusu":null,"yapamam":null,"guven":"${if (sure) "yuksek" else "dusuk"}",""" +
                """"adimlar":[${steps.joinToString(",")}]}"""
    }

    /** The next command came while the page was still being read: nothing is sent, so that one is not kept waiting. */
    @Test
    fun givenUpWhileThePageIsReadAsksNothing() {
        val transport = FakeTransport { FakeTransport.ok(FakeTransport.PLAN_RESULT) }
        lateinit var l: LanguageModelLayer
        var other = true
        l = layer(transport, FakeExecutor { completed() }, onLook = { now += 5; if (other) l.giveUp() })
        l.plan(Command("tam ekran yap"))
        assertEquals(0, transport.requests.size)
        other = false
        now += 5
        l.plan(Command("ekran ayarını aç"))
        assertEquals("the next one is asked as always", 1, transport.requests.size)
    }

    // --- acceptance: clarification, rules first, readback ---

    @Test
    fun clarificationComesInThePlanCallAndTheAnswerGivesAPlanToConfirm() {
        val question = """{"geri_okuma":"","netlestirme_sorusu":"Hangi ayarı?","yapamam":null,"guven":"dusuk","adimlar":[]}"""
        val transport = FakeTransport { if (it == 1) FakeTransport.ok(question) else FakeTransport.ok(FakeTransport.PLAN_RESULT) }
        val executor = FakeExecutor { completed() }
        val ask = layer(transport, executor).decide(Command("ayarı aç")) as Decision.Ask
        assertEquals(1, transport.requests.size) // the question came in the one plan call (FG-100, NFG-24)

        val act = ask.pending.answer(Command("ekran")) as Decision.Act
        assertEquals(2, transport.requests.size)
        assertTrue(act.action is Action.RunPlan)
        assertTrue(act.certain)
        assertEquals("ONAY:Ekran ayarını açayım mı?", act.readback) // FG-07: read back first
        assertTrue(executor.runs.isEmpty()) // nothing runs before the yes
    }

    @Test
    fun beingSentToTheSettingsIsNoAnswer() {
        val away = """{"geri_okuma":"","komut":null,"anlam":"yok","cevap":"Bunu göremem, Ayarlar'dan veri kullanımına bakabilirsiniz.","netlestirme_sorusu":null,"yapamam":null,"guven":"yuksek","adimlar":[]}"""
        val transport = FakeTransport { if (it == 1) FakeTransport.ok(away) else FakeTransport.ok(plan(TAP_2)) }
        val act = layer(transport, FakeExecutor { completed() }).decide(Command("hangi uygulama çok internet harcıyor")) as Decision.Act
        assertTrue(act.action is Action.RunPlan)
        assertEquals(2, transport.requests.size)
    }

    @Test
    fun aChoiceTheCommandDoesNotNameIsLeftToTheUser() {
        val radio = tr.yasliasistan.core.screen.ElementRole.RADIO
        snapshot = CloudFixtures.screen(CloudFixtures.el(1, "Varsayılan", role = radio), CloudFixtures.el(2, "Gothic Bold", role = radio), CloudFixtures.el(3, "Roboto", role = radio))
        fun run(said: String): Int {
            val executor = FakeExecutor { completed() }
            val l = layer(FakeTransport { FakeTransport.ok(plan(TAP_2)) }, executor)
            l.run((l.decide(Command(said)) as Decision.Act).action as Action.RunPlan)
            return executor.runs.size
        }
        assertEquals(0, run("yazı tipimi değiştir"))
        assertTrue(run("yazı tipimi gothic bold olarak değiştir") > 0)
    }

    @Test
    fun aRuleAnswerMakesNoModelCall() {
        val transport = FakeTransport()
        val executor = FakeExecutor { completed() }
        val engine = DecisionEngine(
            rules = RuleLayer(listOf(Rule { c -> if ("kural" in c.raw) Decision.Say("KURAL") else null })),
            languageModel = layer(transport, executor),
        )
        assertEquals(DecisionSource.RULE, engine.resolve(Command("kural ile çöz")).source)
        assertEquals(0, transport.requests.size)
        assertTrue(executor.runs.isEmpty())
    }

    @Test
    fun aSurePlanStartsAtOnceAndAnUnsureOneIsAsked() {
        val act = layer(FakeTransport(), FakeExecutor { completed() }).decide(Command("ekran ayarlarını aç")) as Decision.Act
        val action = act.action as Action.RunPlan
        assertEquals(Risk.LOW, RiskClassifier.DEFAULT.assess(action)) // every risky step in it is still asked on its own
        val unsure = layer(FakeTransport { FakeTransport.ok(FakeTransport.PLAN_RESULT_UNSURE) }, FakeExecutor { completed() }).decide(Command("ekran ayarlarını aç")) as Decision.Act
        assertEquals(Risk.MEDIUM, RiskClassifier.DEFAULT.assess(unsure.action))
        assertFalse("ekran" in action.toString())
    }

    @Test
    fun lowConfidencePlanIsAskedAsUnsure() {
        val act = layer(FakeTransport { FakeTransport.ok(FakeTransport.PLAN_RESULT_UNSURE) }, FakeExecutor { completed() })
            .decide(Command("ekran ayarlarını aç")) as Decision.Act
        assertFalse(act.certain)
        assertEquals("EMIN_DEGILIM:Ekran ayarını açayım mı?", act.readback)
        assertFalse(act.readback!!.any(Char::isDigit)) // no percentage
    }

    // --- acceptance: re-plan with the fresh screen inside the budget ---

    @Test
    fun mismatchReplansWithTheFreshScreen() {
        val transport = FakeTransport { if (it == 1) FakeTransport.ok(FakeTransport.PLAN_RESULT) else FakeTransport.ok(plan(TAP_2, DONE_STEP)) }
        val executor = FakeExecutor { n ->
            if (n == 1) {
                snapshot = fresh
                mismatch(StepProblem.NOT_FOUND)
            } else {
                completed()
            }
        }
        val l = layer(transport, executor)
        val action = (l.decide(Command("yazı boyutunu büyüt")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))

        assertEquals(2, transport.requests.size)
        val second = userText(transport, 1)
        assertTrue(second, "Yazı boyutu" in second && "Kalan işi".lowercase() in second.lowercase())
        assertFalse(second, "Bağlantılar" in second) // the old screen is not sent again
        assertEquals(listOf(10, 9), executor.runs.map { it.second }) // budget carries over
        val retried = executor.runs[1].first
        assertEquals(2, retried.size)
        assertEquals(2, (actionOf(retried[0]) as ScreenAction.Tap).target.id)
        assertEquals(ScreenAction.Done, actionOf(retried[1]))
    }

    @Test
    fun planWithoutDoneContinuesOnTheNewScreenAndDoneEndsIt() {
        val transport = FakeTransport { if (it == 1) FakeTransport.ok(FakeTransport.PLAN_RESULT) else FakeTransport.ok(plan(DONE_STEP)) }
        val executor = FakeExecutor { snapshot = fresh; completed() }
        val l = layer(transport, executor)
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))
        assertEquals(2, transport.requests.size)
        assertEquals(2, executor.runs.size)
    }

    /**
     * U-4 device bug: "Wi-Fi'ı kapat" opened Settings, tapped "Bağlantılar", then stopped with
     * "Ekran değişti": the plan's next step named an element of the old page. A screen change made
     * by the plan's own step is progress, so the model is asked again on the new page.
     */
    @Test
    fun screenChangedByThePlansOwnStepReplansAndContinuesToTheGoal() {
        val transport = FakeTransport { n ->
            when (n) {
                1 -> FakeTransport.ok(FakeTransport.PLAN_RESULT)
                2 -> FakeTransport.ok(plan(TAP_2))
                else -> FakeTransport.ok(plan(DONE_STEP))
            }
        }
        val executor = FakeExecutor { n ->
            snapshot = fresh
            if (n == 1) mismatch(StepProblem.SCREEN_CHANGED, done = 1) else completed()
        }
        val l = layer(transport, executor)
        val action = (l.decide(Command("wi-fi'ı kapat")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))
        assertEquals(3, transport.requests.size) // first plan, the new page, then "done"
        assertEquals(3, executor.runs.size)
        assertTrue(userText(transport, 1), "Yazı boyutu" in userText(transport, 1)) // the fresh page went with it
        assertTrue(asked.isEmpty()) // confident plans are not asked about again
    }

    @Test
    fun screenChangedBeforeAnyStepOfThePartStillEndsTheTask() {
        val transport = FakeTransport()
        val l = layer(transport, FakeExecutor { mismatch(StepProblem.SCREEN_CHANGED, done = 0).copy(screen = elsewhere) })
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("SORU", l.run(action)) // NFG-07: the user moved the screen
        assertEquals(1, transport.requests.size)
    }

    /** Device finding: a misread command led the model to "Geri ara" in the call log. It is not even offered. */
    @Test
    fun aPlanNeverPressesACallButton() {
        val dialer = "com.samsung.android.dialer"
        snapshot = tr.yasliasistan.core.action.ActionFixtures.screen(
            tr.yasliasistan.core.action.ActionFixtures.el(1, "Tuş takımı", tr.yasliasistan.core.screen.Bounds(0, 0, 100, 100), pkg = dialer),
            tr.yasliasistan.core.action.ActionFixtures.el(2, "Geri ara", tr.yasliasistan.core.screen.Bounds(0, 200, 500, 300), pkg = dialer), pkg = dialer,
        )
        val transport = FakeTransport { FakeTransport.ok(plan(TAP_2)) }
        val executor = FakeExecutor { completed() }
        val l = LanguageModelLayer(
            client = CloudClient(gate, { CloudFixtures.config }, transport), phrases = Phrases, newMasking = { MaskingSession() }, screen = { snapshot },
            scope = { tr.yasliasistan.core.masking.ScreenScope(allowedPackages = setOf(dialer)) }, installedApps = { emptyList() }, executor = executor, clock = { now },
        )
        val action = (l.decide(Command("sudoku bul")) as Decision.Act).action as Action.RunPlan
        l.run(action)
        assertTrue(executor.runs.isEmpty())
    }

    @Test
    fun stepBudgetEndsTheLoopWithoutAnotherCall() {
        val transport = FakeTransport()
        val executor = FakeExecutor { mismatch(StepProblem.NO_REACTION, done = 1) } // 2 actions used
        val l = layer(transport, executor, budget = 2)
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("BUTCE", l.run(action))
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun replanLimitEndsTheLoop() {
        // B5: the second plan taps something else; the same tap again would not be run at all.
        val transport = FakeTransport { FakeTransport.ok(if (it == 1) FakeTransport.PLAN_RESULT else plan(TAP_1)) }
        val executor = FakeExecutor { mismatch(StepProblem.UNEXPECTED_PAGE) }
        val l = layer(transport, executor, replans = 1)
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("BUTCE", l.run(action))
        assertEquals(2, transport.requests.size) // first plan + one re-plan
        assertEquals(2, executor.runs.size)
    }

    @Test
    fun endsThatANewPlanMustNotFixMakeNoCall() {
        val endings = listOf(
            mismatch(StepProblem.SCREEN_CHANGED).copy(screen = elsewhere) to "SORU", // the user moved on: last word is theirs (NFG-07)
            mismatch(StepProblem.UNEXPECTED_WINDOW) to "SORU", // G-28
            TaskOutcome.Declined(0, "HAYIR", null) to "HAYIR", // risk gate: no yes
            TaskOutcome.Refused(RefusalReason.VERIFICATION_CODE_SCREEN, 0, "KOD_EKRANI") to "KOD_EKRANI", // G-27
            TaskOutcome.HandedOver(HandOverReason.SECRET_FIELD, 0, "SIZ_YAZIN", null) to "SIZ_YAZIN",
            TaskOutcome.Stopped(0) to "DURDUM", // "Dur"
            TaskOutcome.BudgetExceeded(3, "BUTCE_DOLDU", null) to "BUTCE_DOLDU",
        )
        for ((outcome, said) in endings) {
            val transport = FakeTransport()
            val l = layer(transport, FakeExecutor { outcome })
            val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
            assertEquals(outcome.toString(), said, l.run(action))
            assertEquals(outcome.toString(), 1, transport.requests.size)
        }
    }

    // --- low confidence in the middle of a task (FG-82) ---

    @Test
    fun unsureNewPlanIsAskedAndNotRunWithoutYes() {
        val transport = FakeTransport { if (it == 1) FakeTransport.ok(FakeTransport.PLAN_RESULT) else FakeTransport.ok(plan(DONE_STEP, sure = false)) }
        val executor = FakeExecutor { mismatch(StepProblem.NOT_FOUND) }
        val l = layer(transport, executor) // confirmer says no
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("DURDUM", l.run(action))
        assertEquals(1, executor.runs.size)
        assertEquals(1, asked.size)
        assertEquals("EMIN_DEGILIM:Yazı boyutunu açayım.", asked.single().intent)
        assertTrue(asked.single().risk.needsConfirmation)
    }

    @Test
    fun unsureNewPlanRunsAfterYes() {
        val transport = FakeTransport { if (it == 1) FakeTransport.ok(FakeTransport.PLAN_RESULT) else FakeTransport.ok(plan(DONE_STEP, sure = false)) }
        val executor = FakeExecutor { n -> if (n == 1) mismatch(StepProblem.NOT_FOUND) else completed() }
        val l = layer(transport, executor, confirmer = { asked += it; true })
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))
        assertEquals(2, executor.runs.size)
    }

    @Test
    fun questionOrCannotDoOnReplanEndsTheTask() {
        val question = """{"geri_okuma":"","netlestirme_sorusu":"Hangisi?","yapamam":null,"guven":"dusuk","adimlar":[]}"""
        val cannot = """{"geri_okuma":"","netlestirme_sorusu":null,"yapamam":"Bunu yapamam.","guven":"yuksek","adimlar":[]}"""
        for ((answer, said) in listOf(question to "Hangisi?", cannot to "Bunu yapamam.")) {
            val transport = FakeTransport { if (it == 1) FakeTransport.ok(FakeTransport.PLAN_RESULT) else FakeTransport.ok(answer) }
            val executor = FakeExecutor { mismatch(StepProblem.NOT_FOUND) }
            val l = layer(transport, executor)
            val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
            assertEquals(said, l.run(action))
            assertEquals(1, executor.runs.size)
        }
    }

    // --- masking and consent on re-plans ---

    @Test
    fun replanSendsOnlyMaskedCommandAndScreen() {
        snapshot = CloudFixtures.screen(
            CloudFixtures.el(1, "Mesaj yazın", pkg = CloudFixtures.WHATSAPP, role = ElementRole.TEXT_FIELD, editable = true),
            pkg = CloudFixtures.WHATSAPP,
        )
        val typePlan = """{"geri_okuma":"[KISI_1]'e merhaba yazayım.","netlestirme_sorusu":null,"yapamam":null,"guven":"yuksek",""" +
            """"adimlar":[{"eylem":"type","oge":1,"yon":null,"uzunluk":null,"metin":"merhaba","uygulama":null,""" +
            """"bekleme_ms":null,"neden":null,"beklenen_durum":"Metin yazıldı"}]}"""
        val transport = FakeTransport { if (it == 1) FakeTransport.ok(typePlan) else FakeTransport.ok(plan(DONE_STEP)) }
        val executor = FakeExecutor { n -> if (n == 1) mismatch(StepProblem.NO_REACTION) else completed() }
        val l = layer(transport, executor)
        val act = l.decide(Command("Ayşe Test'e WhatsApp'tan merhaba yaz")) as Decision.Act
        assertEquals("ONAY:Ayşe Test'e merhaba yazayım.", act.readback) // unmasked on the device only
        assertEquals("BITTI", l.run(act.action as Action.RunPlan))

        assertEquals(2, transport.requests.size)
        for (i in 0..1) {
            val sent = userText(transport, i)
            assertTrue(sent, "[KISI_1]" in sent)
            assertFalse(sent, "Ayşe" in sent)
        }
        assertEquals("merhaba", (actionOf(executor.runs[0].first.single()) as ScreenAction.TypeText).text)
    }

    @Test
    fun secretOnTheFreshScreenStopsTheReplanBeforeSending() {
        val transport = FakeTransport()
        val executor = FakeExecutor {
            snapshot = CloudFixtures.screen(CloudFixtures.el(1, "Doğrulama kodunuz: 482915", kind = TextKind.OTHER_TEXT))
            mismatch(StepProblem.NOT_FOUND)
        }
        val l = layer(transport, executor)
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("GIZLI", l.run(action))
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun consentWithdrawnMidTaskSendsNothingMore() {
        val transport = FakeTransport()
        val executor = FakeExecutor { gate.allowed = false; mismatch(StepProblem.NOT_FOUND) }
        val l = layer(transport, executor)
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("IZIN_YOK", l.run(action))
        assertEquals(1, transport.requests.size)
    }

    // --- G-38 device finding: stop when the goal is visibly reached ---

    private fun option(id: Int, label: String, role: ElementRole = ElementRole.BUTTON, checked: Boolean = false) =
        CloudFixtures.el(id, label, role = role).copy(checkable = true, checked = checked)

    /** "Karanlık modu kapat": "Aydınlık" was tapped; a new plan that taps it again is not run. */
    @Test
    fun repeatedTapOnTheJustTappedOptionEndsAsDone() {
        snapshot = CloudFixtures.screen(option(1, "Karanlık", checked = true), option(2, "Aydınlık"))
        val transport = FakeTransport { FakeTransport.ok(plan(TAP_2)) } // the model keeps answering "tap Aydınlık"
        val executor = FakeExecutor {
            snapshot = CloudFixtures.screen(option(1, "Karanlık"), option(2, "Aydınlık", checked = true))
            completed()
        }
        val l = layer(transport, executor, replans = 3)
        val action = (l.decide(Command("karanlık modu kapat")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))
        assertEquals(1, executor.runs.size) // tapped once, not until the re-plan limit
        assertEquals(2, transport.requests.size)
    }

    @Test
    fun tapOnAnAlreadySelectedRadioEndsAsDone() {
        val transport = FakeTransport { n -> if (n == 1) FakeTransport.ok(FakeTransport.PLAN_RESULT) else FakeTransport.ok(plan(TAP_2)) }
        val executor = FakeExecutor {
            snapshot = CloudFixtures.screen(
                option(1, "Karanlık", role = ElementRole.RADIO),
                option(2, "Aydınlık", role = ElementRole.RADIO, checked = true),
            )
            completed()
        }
        val l = layer(transport, executor)
        val action = (l.decide(Command("karanlık modu kapat")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))
        assertEquals(1, executor.runs.size)
    }

    /** A switch that is on and was not tapped yet is tapped ("kapat" needs that tap). */
    @Test
    fun firstTapOnASwitchThatIsOnStillRuns() {
        val transport = FakeTransport { n ->
            when (n) {
                1 -> FakeTransport.ok(FakeTransport.PLAN_RESULT)
                2 -> FakeTransport.ok(plan(TAP_2))
                else -> FakeTransport.ok(plan(DONE_STEP))
            }
        }
        val executor = FakeExecutor {
            snapshot = CloudFixtures.screen(CloudFixtures.el(1, "Ekran"), option(2, "Karanlık mod", role = ElementRole.SWITCH, checked = true))
            completed()
        }
        val l = layer(transport, executor)
        val action = (l.decide(Command("karanlık modu kapat")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))
        assertEquals(3, executor.runs.size)
    }

    /** "İleri" on every page of a wizard is an ordinary button: tapping it again is progress. */
    @Test
    fun repeatedTapOnAnOrdinaryButtonKeepsGoing() {
        snapshot = CloudFixtures.screen(CloudFixtures.el(1, "Geri"), CloudFixtures.el(2, "İleri"))
        val transport = FakeTransport { n -> if (n <= 2) FakeTransport.ok(plan(TAP_2)) else FakeTransport.ok(plan(DONE_STEP)) }
        // B5: each page of a real wizard differs (its title); the same button on the *same* page is a loop.
        val executor = FakeExecutor { n ->
            snapshot = CloudFixtures.screen(CloudFixtures.el(1, "Geri"), CloudFixtures.el(2, "İleri"), CloudFixtures.el(3, "Sayfa $n"))
            completed()
        }
        val l = layer(transport, executor)
        val action = (l.decide(Command("kurulumu bitir")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))
        assertEquals(3, executor.runs.size)
    }

    // --- B5: getting unstuck ---

    @Test
    fun theSameStepOnTheSameScreenIsNotRunAgainAndOtherWaysAreTriedInOrder() {
        val transport = FakeTransport() // always "tap 2" on a screen that never changes
        val executor = FakeExecutor { completed() }
        val l = layer(transport, executor, budget = 25, replans = 12)
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("BUTCE", l.run(action))
        // The tap once, and one page back done by the phone itself.
        assertEquals(2, executor.runs.size)
        assertEquals(ScreenAction.Back, actionOf(executor.runs[1].first.single()))
        val notes = (1 until transport.requests.size).map { userText(transport, it) }
        assertEquals(4, notes.size)
        assertFalse(notes[0], Recovery.entries.any { it.note in notes[0] })
        Recovery.entries.forEachIndexed { i, r -> assertTrue(notes[i + 1], r.note in notes[i + 1]) }
    }

    @Test
    fun newPlansAreToldWhatWasTried() {
        val transport = FakeTransport { FakeTransport.ok(if (it == 1) FakeTransport.PLAN_RESULT else if (it == 2) plan(SCROLL) else plan(DONE_STEP)) }
        val executor = FakeExecutor { n -> if (n == 1) mismatch(StepProblem.NO_REACTION) else completed() }
        val l = layer(transport, executor)
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))
        assertFalse("<gecmis>" in userText(transport, 0))
        assertTrue(userText(transport, 1), "1. tap 'Ekran': ekran değişmedi" in userText(transport, 1))
        assertTrue(userText(transport, 2), "2. scroll down: oldu" in userText(transport, 2))
    }

    @Test
    fun aMaskedNameNeverEntersTheHistory() {
        snapshot = CloudFixtures.screen(CloudFixtures.el(1, "Yeni"), CloudFixtures.el(2, "Ayşe Test"))
        val transport = FakeTransport { FakeTransport.ok(if (it == 1) FakeTransport.PLAN_RESULT else plan(DONE_STEP)) }
        val executor = FakeExecutor { n -> if (n == 1) mismatch(StepProblem.NO_REACTION) else completed() }
        val l = layer(transport, executor)
        val action = (l.decide(Command("kişiyi aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))
        val sent = userText(transport, 1)
        assertTrue(sent, "1. tap: ekran değişmedi" in sent)
        assertFalse(sent, "Ayşe" in sent)
    }

    @Test
    fun aTaskEndsAfterThreeMinutesAndOgretTakesItsGoal() {
        val transport = FakeTransport { n -> FakeTransport.ok(if (n % 2 == 1) FakeTransport.PLAN_RESULT else plan(TAP_1)) }
        val executor = FakeExecutor { n ->
            now += 100_000
            snapshot = CloudFixtures.screen(CloudFixtures.el(1, "Bir $n"), CloudFixtures.el(2, "İki $n"))
            completed()
        }
        val l = layer(transport, executor, budget = 25, replans = 12)
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("BUTCE", l.run(action))
        assertEquals(2, executor.runs.size)
        assertEquals("ekran ayarlarını aç", l.takeUnfinished())
        assertEquals(null, l.takeUnfinished())
    }

    @Test
    fun oneBadlyFormedAnswerInTheMiddleIsAskedForAgain() {
        val transport = FakeTransport { n -> FakeTransport.ok(if (n == 1) FakeTransport.PLAN_RESULT else if (n == 2) "{}" else plan(DONE_STEP)) }
        val l = layer(transport, FakeExecutor { completed() })
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("BITTI", l.run(action))
        assertEquals(3, transport.requests.size)
    }

    @Test
    fun aConnectionLostInTheMiddleIsSaidAsSuch() {
        val phrases = object : LlmPhrases by Phrases {
            override fun connectionLost() = "KESILDI"
            override fun offerInternet() = "ACAYIM_MI"
            override fun openingFix() = "ACIYORUM"
        }
        fun make(t: FakeTransport) = LanguageModelLayer(
            client = CloudClient(gate, { CloudFixtures.config }, t), phrases = phrases, newMasking = { MaskingSession(CloudFixtures.contacts) },
            screen = { snapshot }, scope = { CloudFixtures.scope }, installedApps = { CloudFixtures.apps },
            executor = FakeExecutor { completed() },
        )
        val l = make(FakeTransport { if (it == 1) FakeTransport.ok(FakeTransport.PLAN_RESULT) else TransportResult.NetworkError })
        val action = (l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan
        assertEquals("KESILDI", l.run(action))
        // Before anything started: the page that fixes it is offered, and only opened after a yes.
        val offer = make(FakeTransport { TransportResult.NetworkError }).decide(Command("ekran ayarlarını aç")) as Decision.Act
        assertEquals(Action.OpenFix(AppFix.INTERNET), offer.action)
        assertFalse(offer.certain)
        assertEquals("ACAYIM_MI", offer.readback)
    }

    /** Device finding: "open Settings, then tap (nothing)" was thrown away whole. */
    @Test
    fun guessesAboutAPageNotSeenYetAreLeftOut() {
        val open = """{"eylem":"open_app","oge":null,"yon":null,"uzunluk":null,"metin":null,"uygulama":"com.android.settings","bekleme_ms":null,"neden":null,"beklenen_durum":"Ayarlar"}"""
        val blind = TAP_2.replace("\"oge\":2", "\"oge\":null")
        val l = layer(FakeTransport { FakeTransport.ok(plan(open, blind, DONE_STEP)) }, FakeExecutor { completed() })
        val action = (l.decide(Command("yazılım sürümünü göster")) as Decision.Act).action as Action.RunPlan
        assertEquals(1, action.plan.steps.size)
        assertTrue(action.plan.steps.single().action is ScreenAction.OpenApp)
        // A bad step before leaving the page still rejects everything.
        val bad = layer(FakeTransport { FakeTransport.ok(plan(blind, open)) }, FakeExecutor { completed() }).decide(Command("yazılım sürümünü göster"))
        assertEquals(Decision.Say("ANLAMADIM"), bad)
    }

    @Test
    fun withoutAnOpenedPageItDoesNotGoBackOutOfTheApp() {
        val executor = FakeExecutor { mismatch(StepProblem.NO_REACTION) }
        val transport = FakeTransport()
        val l = layer(transport, executor, budget = 25, replans = 12)
        assertEquals("BUTCE", l.run((l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan))
        assertEquals(1, executor.runs.size)
        assertTrue(Recovery.SETTINGS_SEARCH.note in userText(transport, transport.requests.size - 1))
    }

    /** Device finding: "Varsayılan uygulamalar" belongs to the permission app; the model went back to Settings. */
    @Test
    fun aTapThatOpensAPageOutsideTheAllowedAppsLeavesItOpenForTheUser() {
        val transport = FakeTransport { FakeTransport.ok(plan(TAP_2)) }
        val executor = FakeExecutor {
            snapshot = CloudFixtures.screen(CloudFixtures.el(1, "Tarayıcı", pkg = CloudFixtures.OTHER), pkg = CloudFixtures.OTHER)
            completed()
        }
        val l = layer(transport, executor)
        assertEquals("SIZDE", l.run((l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan))
        assertEquals(1, executor.runs.size)
        assertEquals(1, transport.requests.size) // nothing about that page was sent
    }

    @Test
    fun aHomePageAfterAnotherStepIsPlannedAgain() {
        val transport = FakeTransport { FakeTransport.ok(if (it == 1) plan(SCROLL) else plan(DONE_STEP)) }
        val executor = FakeExecutor {
            snapshot = CloudFixtures.screen(pkg = CloudFixtures.OTHER)
            completed()
        }
        val l = layer(transport, executor)
        assertEquals("BITTI", l.run((l.decide(Command("ekran ayarlarını aç")) as Decision.Act).action as Action.RunPlan))
        assertEquals(2, transport.requests.size)
    }

    /** Device finding: the backup model asked the user for a row number. Such a question is never read out. */
    @Test
    fun aQuestionAboutRowNumbersIsNotReadToTheUser() {
        fun question(text: String) = """{"geri_okuma":"","netlestirme_sorusu":"$text","yapamam":null,"guven":"dusuk","adimlar":[]}"""
        for (text in listOf("Depolama seçeneği hangi numarada?", "Depolama bölümünün satır numarasını söyleyebilir misiniz?")) {
            val transport = FakeTransport { FakeTransport.ok(if (it == 1) question(text) else plan(TAP_2)) }
            val act = layer(transport, FakeExecutor { completed() }).decide(Command("depolama sayfasını aç")) as Decision.Act
            assertTrue(act.action is Action.RunPlan)
            assertEquals(2, transport.requests.size)
            assertTrue("numarası bilemez" in userText(transport, 1))
            val stubborn = FakeTransport { FakeTransport.ok(question(text)) }
            assertEquals(Decision.Say("ANLAMADIM"), layer(stubborn, FakeExecutor { completed() }).decide(Command("depolama sayfasını aç")))
            assertEquals(2, stubborn.requests.size)
        }
        // A real question still reaches the user.
        for (text in listOf("Hangi numarayı arayayım?", "Hangi menüyü açayım?")) {
            val asks = FakeTransport { FakeTransport.ok(question(text)) }
            assertTrue(layer(asks, FakeExecutor { completed() }).decide(Command("depolama sayfasını aç")) is Decision.Ask)
            assertEquals(1, asks.requests.size)
        }
    }
}
