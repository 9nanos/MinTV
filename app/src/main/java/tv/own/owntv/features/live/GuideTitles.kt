package tv.own.owntv.features.live

/**
 * A guide title as the screen shows it. The provider marks live broadcasts with superscript letters
 * after the title ("SHL : Rögle - Färjestad ᴸᶦᵛᵉ"); the mark stays in the stored guide, where it tells a
 * live broadcast from a replay, but is not shown.
 */
internal object GuideTitles {
    // Runs of two or more superscript modifier letters (U+1D2C–U+1D6A, U+1D9C–U+1DBF, ⁱ ⁿ).
    private val superscript = Regex("\\s*[\\u1D2C-\\u1D6A\\u1D9C-\\u1DBF\\u2071\\u207F]{2,}\\s*")

    fun display(raw: String): String = if (raw.none { it in '\u1D2C'..'\u1DBF' || it == '\u2071' || it == '\u207F' }) raw
        else superscript.replace(raw, " ").trim()
}
