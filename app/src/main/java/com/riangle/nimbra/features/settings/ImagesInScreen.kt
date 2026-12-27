package com.riangle.nimbra.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.riangle.nimbra.R
import com.riangle.nimbra.design.GroupCard
import com.riangle.nimbra.design.GroupFootnote
import com.riangle.nimbra.design.NimbraIcon
import com.riangle.nimbra.design.SheetLeading
import com.riangle.nimbra.design.ToggleRow
import com.riangle.nimbra.model.AppModel
import com.riangle.nimbra.model.AppState
import com.riangle.nimbra.model.setLoadsImages

/**
 * 08 · Settings · Appearance · Always load images in (iOS: ImagesInView): a switch for each
 * account, whose mail loads its remote images although Load remote images is off, as on the
 * Mac. Shown with that on too, as the list of senders is ([ImagesFromScreen]).
 */
@Composable
fun ImagesInScreen(model: AppModel, state: AppState, onBack: () -> Unit) {
    SettingsScreen(stringResource(R.string.always_load_images_in), SheetLeading.Back, onBack) {
        GroupCard {
            state.allAccounts.forEachIndexed { index, account ->
                // Its full address without a nickname: two accounts can share a domain.
                ToggleRow(
                    account.nickname.ifEmpty { account.email }, account.id in state.imagesIn,
                    { on -> model.setLoadsImages(account.id, on) },
                    icon = NimbraIcon.Mail, divider = index > 0,
                )
            }
        }
        GroupFootnote(stringResource(R.string.images_in_footnote))
    }
}
