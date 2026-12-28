package tr.yasliasistan.core.guide

import tr.yasliasistan.core.text.TurkishText

/** A paid result between the real ones. */
internal object Adverts {
    fun isOne(label: String) = TurkishText.tokens(label).any { it in ADVERT }

    private val ADVERT = setOf("reklam", "sponsorlu", "sponsored", "ad")
}
