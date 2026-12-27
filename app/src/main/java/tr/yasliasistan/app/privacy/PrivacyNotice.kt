package tr.yasliasistan.app.privacy

import tr.yasliasistan.app.BuildConfig
import tr.yasliasistan.core.consent.ConsentPurpose
import tr.yasliasistan.core.consent.DataControllerInfo

/**
 * Version of the privacy notice and consent texts (strings named `privacy_*` and the reused
 * `a11y_disclosure_*`). Bump [TEXT_VERSION] and [TEXT_DATE] whenever their meaning changes:
 * every consent whose own text changed ([changedIn]) then counts as outdated and is asked again. PrivacyTextVersionTest fails
 * when the texts change without updating its fingerprint.
 */
object PrivacyNotice {
    const val TEXT_VERSION = 7
    const val TEXT_DATE = "27.12.2026"

    /** The version in which the text of one consent last changed its meaning (7: the voice consent is new, the others are the same). */
    fun changedIn(purpose: ConsentPurpose): Int = if (purpose == ConsentPurpose.VOICE_TRANSFER) 7 else 6

    /** Data controller identity from app/veri-sorumlusu.properties (via BuildConfig). */
    val dataController: DataControllerInfo
        get() = DataControllerInfo(
            name = BuildConfig.DATA_CONTROLLER_NAME.ifBlank { DataControllerInfo.NAME_PLACEHOLDER },
            contact = BuildConfig.DATA_CONTROLLER_CONTACT.ifBlank { DataControllerInfo.CONTACT_PLACEHOLDER },
        )
}
