package tr.yasliasistan.core.contacts

/** One address-book entry; only id and display name are needed. */
data class ContactName(val id: String, val displayName: String) {
    override fun toString() = "ContactName(id=$id)"
}

/**
 * Source of address-book names. The Android implementation (READ_CONTACTS, PLAN G-36) lives in
 * `:app`; without the permission it returns an empty list.
 */
fun interface ContactNameSource {
    fun contactNames(): List<ContactName>
}
