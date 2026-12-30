package dev.metalcated.mirador.design

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.metalcated.mirador.R

private val Geist = FontFamily(
    Font(R.font.geist_regular, FontWeight.Normal),
    Font(R.font.geist_medium, FontWeight.Medium),
    Font(R.font.geist_semi_bold, FontWeight.SemiBold),
)
private val GeistMono = FontFamily(Font(R.font.geist_mono_medium, FontWeight.Medium))
private val Heading = FontFamily(
    Font(R.font.heading_regular, FontWeight.Normal),
    Font(R.font.heading_italic, FontWeight.Normal, FontStyle.Italic),
)

/**
 * The `iOS/…` text styles from the Figma file, as the iOS app's `MiradorTextStyle`: Geist for
 * the interface, Mirador's own heading font (a cut of Geologica, made by the desktop repo's
 * scripts/heading-font) for titles, Geist Mono for overlines. Sizes are in sp, so they follow
 * the font size the person set. Tracking is a percentage of the size.
 */
enum class MiradorTextStyle(
    private val family: FontFamily,
    private val weight: FontWeight,
    private val italic: Boolean,
    private val size: Int,
    private val lineHeight: Int,
    private val trackingPercent: Float,
) {
    /** iOS/Large Title: a screen's big title ("Connect your inbox"). */
    LargeTitle(Heading, FontWeight.Normal, false, 32, 40, -3f),
    LargeTitleItalic(Heading, FontWeight.Normal, true, 32, 40, -3f),
    /** iOS/Title: a sheet's big title. */
    Title(Heading, FontWeight.Normal, false, 26, 34, -3f),
    TitleItalic(Heading, FontWeight.Normal, true, 26, 34, -3f),
    /** iOS/Subject: an open thread's subject, in Geist as on the Mac. */
    Subject(Geist, FontWeight.SemiBold, false, 22, 28, 0f),
    /** The Inbox zero headline. */
    Display(Heading, FontWeight.Normal, false, 52, 66, -3f),
    DisplayItalic(Heading, FontWeight.Normal, true, 52, 66, -3f),
    /** The line under Inbox zero. */
    Quote(Heading, FontWeight.Normal, true, 18, 26, -1f),
    Headline(Geist, FontWeight.SemiBold, false, 17, 22, -1f),
    Body(Geist, FontWeight.Normal, false, 17, 24, -0.6f),
    BodyMedium(Geist, FontWeight.Medium, false, 17, 24, -0.6f),
    /** iOS/Reading: a message's text, with room between lines. */
    Reading(Geist, FontWeight.Normal, false, 17, 27, -0.6f),
    /** iOS/Sender: a thread row's sender. */
    Sender(Geist, FontWeight.SemiBold, false, 16, 21, -0.8f),
    Subhead(Geist, FontWeight.Normal, false, 15, 20, -0.4f),
    SubheadMedium(Geist, FontWeight.Medium, false, 15, 20, -0.4f),
    Footnote(Geist, FontWeight.Normal, false, 13, 18, -0.2f),
    Caption(Geist, FontWeight.Medium, false, 12, 16, -0.2f),
    /** iOS/Tab: a tab bar label. */
    Tab(Geist, FontWeight.Medium, false, 10, 12, 0f),
    Mono(GeistMono, FontWeight.Medium, false, 12, 16, 0f),
    /** iOS/Overline: Geist Mono labels ("TODAY", the date). */
    Overline(GeistMono, FontWeight.Medium, false, 11, 14, 8f);

    val style: TextStyle by lazy {
        TextStyle(
            fontFamily = family,
            fontWeight = weight,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            fontSize = size.sp,
            lineHeight = lineHeight.sp,
            letterSpacing = (trackingPercent / 100f).em,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
            // A title too long for one line breaks into even ones, not one word on its own.
            lineBreak = if (family === Heading) LineBreak.Heading else LineBreak.Unspecified,
        )
    }
}
