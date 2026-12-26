package tr.yasliasistan.core.risk

/** The apps the user turned off for the assistant (every other app except banks is on). */
data class AllowedAppChoices(val removed: Set<String> = emptySet()) {

    fun isOn(packageName: String): Boolean = packageName !in removed

    /** Settings cannot be turned off (most jobs go through it); a bank is never on, whatever is stored ([AppPolicy]). */
    fun with(packageName: String, on: Boolean): AllowedAppChoices = when {
        on -> copy(removed = removed - packageName)
        packageName == ALWAYS_ON -> this
        else -> copy(removed = removed + packageName)
    }

    companion object {
        const val ALWAYS_ON = "com.android.settings"
    }
}
