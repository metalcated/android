package dev.metalcated.mirador.features.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.EncryptionState
import dev.metalcated.mirador.core.KnownOpenPgpKey
import dev.metalcated.mirador.core.MessageSecurity
import dev.metalcated.mirador.core.SecurityScheme
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.ListRow
import dev.metalcated.mirador.design.ListRowChevron
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PillButton
import dev.metalcated.mirador.design.RowDivider
import dev.metalcated.mirador.design.SealChip
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.SheetNavBar
import dev.metalcated.mirador.design.WarningCard
import dev.metalcated.mirador.design.color
import dev.metalcated.mirador.design.fill
import dev.metalcated.mirador.design.icon
import dev.metalcated.mirador.features.mailboxes.title
import dev.metalcated.mirador.features.settings.FactsBlock
import dev.metalcated.mirador.features.settings.FingerprintBlock
import dev.metalcated.mirador.features.settings.detail
import dev.metalcated.mirador.features.settings.keyDate
import dev.metalcated.mirador.features.settings.label
import dev.metalcated.mirador.features.settings.tone
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.Seal
import dev.metalcated.mirador.model.SettingsOpening
import dev.metalcated.mirador.model.addresses
import dev.metalcated.mirador.model.bookKey
import dev.metalcated.mirador.model.openSettings
import dev.metalcated.mirador.model.seals

/** A message's seals, under its sender (23 · Thread · Seal): tapping one opens what it means ([SecuritySheet]). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageSeals(security: MessageSecurity, open: () -> Unit, modifier: Modifier = Modifier) {
    val seals = security.seals
    if (seals.isEmpty()) return
    val hint = stringResource(R.string.security)
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (seal in seals) SealChip(stringResource(seal.title), seal.tone, hint = hint, onClick = open)
    }
}

/** The key a message was signed with took the place of another for its sender: compared before it is trusted. */
@Composable
fun ChangedKeyNotice(address: String, compare: () -> Unit) {
    val colors = MiradorTheme.colors
    WarningCard {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(MiradorIcon.ShieldAlert, tint = colors.accentAmber)
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.key_changed), style = MiradorTextStyle.SubheadMedium.style, color = colors.textPrimary)
                Text(stringResource(R.string.key_changed_detail, address), style = MiradorTextStyle.Subhead.style, color = colors.textSecondary)
            }
        }
        PillButton(stringResource(R.string.compare_fingerprint), accent = true, onClick = compare)
    }
}

/** An OpenPGP key came with the message: Add key puts it in the key book, not verified. */
@Composable
fun AttachedKeyNotice(enabled: Boolean, add: () -> Unit) =
    KeyNotice(MiradorIcon.Key, stringResource(R.string.attached_key), stringResource(R.string.add_key), enabled, add)

/** The message could not be decrypted: why, in place of its body, and the account's Security. */
@Composable
fun LockedNotice(scheme: SecurityScheme, settings: () -> Unit) =
    KeyNotice(MiradorIcon.Lock, stringResource(Seal.Locked.detail(scheme)), stringResource(R.string.security), enabled = true, action = settings)

@Composable
private fun KeyNotice(icon: MiradorIcon, text: String, button: String, enabled: Boolean, action: () -> Unit) {
    val colors = MiradorTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().background(colors.surfaceHover, shape).border(1.dp, colors.borderSubtle, shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, tint = colors.accent)
            Text(text, style = MiradorTextStyle.Subhead.style, color = colors.textPrimary, modifier = Modifier.weight(1f))
        }
        PillButton(button, accent = true, enabled = enabled, onClick = action)
    }
}

/**
 * Security (23 · Seal details): what a message's seal means, who signed it and with what: an
 * OpenPGP key's fingerprint, to compare in Settings, or a certificate's subject, issuer and end.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecuritySheet(model: AppModel, security: MessageSecurity, onDismiss: () -> Unit) {
    val colors = MiradorTheme.colors
    val seal = security.seals.firstOrNull() ?: return
    val signer = security.signature?.signer
    val openpgp = security.scheme == SecurityScheme.OPEN_PGP
    val known by produceState<KnownOpenPgpKey?>(null, signer) {
        value = if (openpgp && signer != null) model.bookKey(signer.fingerprint)?.known else null
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceRaised,
        contentColor = colors.textPrimary,
        scrimColor = colors.scrim,
    ) {
        SheetNavBar(stringResource(R.string.security), SheetLeading.Close, onDismiss)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(56.dp).background(seal.tone.fill, CircleShape), contentAlignment = Alignment.Center) {
                Icon(seal.tone.icon, size = 26.dp, tint = seal.tone.color)
            }
            Text(stringResource(seal.title), style = MiradorTextStyle.Headline.style, color = colors.textPrimary, textAlign = TextAlign.Center)
            Text(
                stringResource(seal.detail(security.scheme)), style = MiradorTextStyle.Subhead.style, color = colors.textSecondary,
                textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = 8.dp),
            )
            val facts = mutableListOf<Pair<String, String>>()
            if (signer != null) {
                facts += stringResource(R.string.signed_by) to (listOf(signer.name) + signer.addresses).filter(String::isNotBlank).distinct().joinToString("\n")
                if (!openpgp) {
                    facts += stringResource(R.string.issued_by) to signer.issuer
                    facts += stringResource(R.string.valid_until) to keyDate(signer.expiresMs)
                }
            }
            known?.let { facts += stringResource(R.string.signing_key) to stringResource(it.origin.label) + " · " + stringResource(it.trust.label) }
            if (security.encryption == EncryptionState.DECRYPTED && seal != Seal.Encrypted) {
                facts += stringResource(R.string.seal_encrypted) to stringResource(R.string.seal_encrypted_detail)
            }
            if (facts.isNotEmpty()) {
                GroupCard {
                    FactsBlock(facts, labelWidth = 80.dp)
                    if (openpgp && signer != null) {
                        RowDivider()
                        FingerprintBlock(signer.fingerprint, details = null)
                        // Only a key the book has can be compared and marked there.
                        if (known != null) {
                            ListRow(stringResource(R.string.compare_fingerprint), icon = MiradorIcon.ShieldCheck, onClick = {
                                onDismiss()
                                model.openSettings(SettingsOpening.Key(signer.fingerprint))
                            }) { ListRowChevron() }
                        }
                    }
                }
            }
        }
    }
}
