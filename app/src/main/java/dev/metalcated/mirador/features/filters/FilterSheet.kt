package dev.metalcated.mirador.features.filters

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.app.regular.ComposeSheet
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.closeFilterForm

/**
 * "Filter messages like this": a new filter's page as a sheet over its conversation, which is
 * there again once it is saved or closed. What was changed is not lost to a tap beside it or a
 * pull: Close and Back leave it then. On a tablet ([centred], the window [width] by
 * [height] dp) the centred page Settings is there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(model: AppModel, state: AppState, centred: Boolean, width: Float, height: Float) {
    val open = state.filterForm?.takeIf { it.source != null }
    /** The one shown, kept while the sheet goes down after it closed. */
    var shown by remember { mutableStateOf(open) }
    val form = open ?: shown ?: return
    if (centred) {
        LaunchedEffect(open) { shown = open }
        if (open == null) return
        ComposeSheet(width, height) {
            Box(Modifier.fillMaxSize().background(MiradorTheme.colors.surfaceRaised).padding(top = 8.dp)) {
                BackHandler { model.closeFilterForm(form) }
                FilterFormScreen(model, state, form, SheetLeading.Close) { model.closeFilterForm(form) }
            }
        }
        return
    }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(open) {
        if (open == null) sheet.hide()
        shown = open
    }
    ModalBottomSheet(
        onDismissRequest = { model.closeFilterForm(form) },
        sheetState = sheet,
        // Going down once it is saved is not a pull.
        sheetGesturesEnabled = !form.isChanged,
        containerColor = MiradorTheme.colors.surfaceRaised,
        contentColor = MiradorTheme.colors.textPrimary,
        dragHandle = null,
        properties = ModalBottomSheetProperties(shouldDismissOnClickOutside = !form.isChanged),
    ) {
        Box(Modifier.fillMaxSize().statusBarsPadding()) {
            FilterFormScreen(model, state, form, SheetLeading.Close) { model.closeFilterForm(form) }
            if (!form.isChanged) BottomSheetDefaults.DragHandle(Modifier.align(Alignment.TopCenter).offset(y = (-16).dp), color = MiradorTheme.colors.textFaint)
        }
    }
}
