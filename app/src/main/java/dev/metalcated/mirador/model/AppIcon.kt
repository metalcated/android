package dev.metalcated.mirador.model

/**
 * The app's icon in the launcher (Settings › Appearance › App icon): the Mac's choices, under
 * its keys. A launcher shows one look by day and by night, so there is no Automatic here. Kept
 * on this phone.
 */
enum class AppIcon(val key: String) {
    /** The app's own icon, the manifest's `icon.mirador`. */
    Sealed("mirador"),
    SealedDark("mirador-dark"),
    Ink("ink"),
    Coast("coast"),
    Fern("fern"),
    Cloud("cloud"),
    Rose("rose"),
    Horizon("horizon"),
    HorizonNight("horizon-night"),
    Letter("letter"),
    LetterDark("letter-dark"),
    Outline("outline"),
    OutlineDark("outline-dark"),
    Swift("swift"),
    SwiftDark("swift-dark");

    /** The manifest's entry that opens the app under this icon, after the app's namespace. */
    val alias: String get() = "icon." + key.replace('-', '_')

    companion object {
        /** The choice kept as [key]; the app's own icon for nothing kept or a value this version does not know. */
        fun of(key: String?): AppIcon = entries.firstOrNull { it.key == key } ?: Sealed
    }
}

/** What shows the app's icon: the phone's launcher, or nothing (tests, previews and the demo). */
fun interface LauncherIcon {
    fun show(icon: AppIcon)

    companion object {
        val None = LauncherIcon {}
    }
}
