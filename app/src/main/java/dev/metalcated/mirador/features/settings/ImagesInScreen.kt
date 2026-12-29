package dev.metalcated.mirador.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.GroupCard
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.ToggleRow
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.setLoadsImages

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
                    icon = MiradorIcon.Mail, divider = index > 0,
                )
            }
        }
        GroupFootnote(stringResource(R.string.images_in_footnote))
    }
}
