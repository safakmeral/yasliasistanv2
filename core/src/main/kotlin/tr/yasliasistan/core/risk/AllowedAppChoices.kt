package tr.yasliasistan.core.risk

/** The user's changes to the default list of allowed apps (B6, "İzinli uygulamalar"). */
data class AllowedAppChoices(val added: Set<String> = emptySet(), val removed: Set<String> = emptySet()) {

    fun allowed(defaults: Set<String> = AppPolicy.DEFAULT_ALLOWED): Set<String> = defaults + added - removed

    /** Bank apps cannot be turned on; Settings cannot be turned off (most jobs go through it). */
    fun with(packageName: String, on: Boolean): AllowedAppChoices = when {
        on && BankBlock.isBlocked(packageName) -> this
        !on && packageName == ALWAYS_ON -> this
        on -> copy(added = added + packageName, removed = removed - packageName)
        else -> copy(added = added - packageName, removed = removed + packageName)
    }

    companion object {
        const val ALWAYS_ON = "com.android.settings"
    }
}
