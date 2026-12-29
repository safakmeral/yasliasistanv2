package tr.yasliasistan.core.screen

/** The home screen of Xiaomi, Redmi and POCO phones; rules for it never run on another phone. */
object XiaomiHome {
    val PACKAGES = setOf("com.miui.home", "com.mi.android.globallauncher")

    /** What marks a folder there is hidden from the plain reading: this screen is read in detail, no other one. */
    fun needsDetail(s: ScreenSnapshot): Boolean = s.windows.any { it.packageName in PACKAGES }

    /** The first app of an open folder is reported as not clickable there, although a tap opens it. */
    fun isAppCell(node: RawNode, packageName: String?): Boolean =
        packageName in PACKAGES && !node.description.isNullOrBlank() && node.children.any { it.viewId?.endsWith("/icon_container") == true }
}
