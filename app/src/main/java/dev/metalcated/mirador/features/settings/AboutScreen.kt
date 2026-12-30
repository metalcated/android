package dev.metalcated.mirador.features.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.BuildConfig
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowChevron
import dev.metalcated.mirador.design.ListRowValue
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.coreVersion

/** 08 · Settings · About (iOS: AboutView): the app and engine versions, its website, privacy, terms and source code, who makes it, and the app it is made from. */
@Composable
fun AboutScreen(model: AppModel, onBack: () -> Unit) {
    val colors = MiradorTheme.colors
    val context = LocalContext.current
    val engine = remember(model) { model.coreVersion() }
    val open: (String) -> Unit = { address ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
        }
    }
    SettingsScreen(stringResource(R.string.about), SheetLeading.Back, onBack) {
        Column(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp).semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                painterResource(R.mipmap.ic_launcher),
                contentDescription = null,
                modifier = Modifier.padding(bottom = 4.dp).size(88.dp).clip(RoundedCornerShape(19.766.dp)),
            )
            Text(stringResource(R.string.app_name), style = MiradorTextStyle.Title.style, color = colors.textPrimary)
            Text(
                stringResource(R.string.version_and_engine, BuildConfig.VERSION_NAME, engine),
                style = MiradorTextStyle.Footnote.style,
                color = colors.textTertiary,
            )
        }
        GroupCard {
            LinkRow(stringResource(R.string.visit_website), MiradorIcon.Link, "https://metalcated.dev/mirador", open, value = "metalcated.dev", divider = false)
            LinkRow(stringResource(R.string.privacy), MiradorIcon.Lock, "https://github.com/metalcated/mirador-desktop/blob/main/docs/privacy.md", open)
            LinkRow(stringResource(R.string.terms), MiradorIcon.File, "https://github.com/metalcated/mirador-desktop/blob/main/LICENSE", open)
            LinkRow(stringResource(R.string.source_code), MiradorIcon.Code, "https://github.com/metalcated/mirador-android", open, value = "GitHub")
        }
        Column {
            Credit(open)
            GroupFootnote(stringResource(R.string.based_on))
        }
    }
}

/**
 * Who makes Mirador, the same in every language: a link as tall as a finger needs, its words
 * right above the next line's.
 */
@Composable
private fun Credit(open: (String) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .linkSemantics(CREDIT, CREDIT_ADDRESS, open)
            .clickable { open(CREDIT_ADDRESS) },
        contentAlignment = Alignment.BottomStart,
    ) {
        GroupFootnote(CREDIT)
    }
}

private const val CREDIT = "© 2026 metalcated.dev"
private const val CREDIT_ADDRESS = "https://metalcated.dev"

/** A row that opens [address] in the browser, as iOS's `Link`, with the [value] it shows, if any. */
@Composable
private fun LinkRow(title: String, icon: MiradorIcon, address: String, open: (String) -> Unit, value: String? = null, divider: Boolean = true) {
    ListRow(
        title,
        icon = icon,
        divider = divider,
        onClick = { open(address) },
        modifier = Modifier.linkSemantics(title, address, open, value),
    ) {
        if (value != null) ListRowValue(value)
        ListRowChevron()
    }
}

/** TalkBack reads it as a link (its [title] carries the [address]), then the [value] it shows, if any. */
private fun Modifier.linkSemantics(title: String, address: String, open: (String) -> Unit, value: String? = null): Modifier =
    clearAndSetSemantics {
        text = buildAnnotatedString {
            withLink(LinkAnnotation.Url(address)) { append(title) }
            if (value != null) append(", $value")
        }
        onClick {
            open(address)
            true
        }
    }
