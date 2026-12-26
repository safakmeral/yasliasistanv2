package tr.yasliasistan.core.llm

import tr.yasliasistan.core.cloud.CloudClient
import tr.yasliasistan.core.cloud.CloudFailure
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.DecisionLayer

/**
 * G-38b: the language-model layer takes part only when the cloud is set up and the user agreed
 * (KVKK consent gate). Without a proxy address/code or without consent it answers nothing, exactly
 * like [tr.yasliasistan.core.decision.LanguageModelOff]: the engine says its usual "cannot do",
 * nothing is masked, read or sent. Other client states (quota pause etc.) go to [layer], which says why.
 */
class CloudReadyLayer(
    private val client: CloudClient,
    private val layer: DecisionLayer,
    /** Jobs the phone can do without the cloud; asked first when the cloud may not be used. */
    private val local: ((Command) -> Decision?)? = null,
    /** B5: the question that opens the consent page; null = nothing is offered. */
    private val offerConsent: (() -> Decision?)? = null,
) : DecisionLayer {
    private var offered = false

    /** The consent page is offered once until the app restarts, so a "no" is not asked about again and again. */
    override fun decide(command: Command): Decision? {
        val state = client.precheck()
        if (state !in NOT_READY) return layer.decide(command)
        local?.invoke(command)?.let { return it }
        if (state != CloudFailure.NO_CONSENT || offered) return null
        return offerConsent?.invoke()?.also { offered = true }
    }

    private companion object {
        val NOT_READY = setOf(CloudFailure.NOT_CONFIGURED, CloudFailure.NO_CONSENT)
    }
}
