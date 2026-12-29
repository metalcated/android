package dev.metalcated.mirador.features.addaccount

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.NoticeLink
import dev.metalcated.mirador.model.PasswordRefusal

/** "How?" under a refusal that wants an app password: the help page on making one. */
@Composable
fun PasswordRefusal.appPasswordLink(): NoticeLink? =
    help?.let { NoticeLink(stringResource(R.string.imap_how), stringResource(R.string.imap_how_label), it) }
