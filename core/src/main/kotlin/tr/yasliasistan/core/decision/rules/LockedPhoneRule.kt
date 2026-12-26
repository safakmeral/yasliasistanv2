package tr.yasliasistan.core.decision.rules

import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.Rule

/**
 * While the phone is locked nobody has shown that they are its owner: only an emergency call and plain
 * spoken answers (the time, the date) are given; for the rest the user is asked to unlock the phone first.
 */
class LockedPhoneRule(private val locked: () -> Boolean, private val sentence: String, private val daily: Rule) : Rule {
    override fun apply(command: Command): Decision? {
        if (!locked()) return null
        val d = daily.apply(command)
        return if (d is Decision.Say || (d is Decision.Act && d.action == DailyAction.Emergency)) d else Decision.Say(sentence)
    }
}
