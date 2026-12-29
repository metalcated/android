package dev.metalcated.mirador.features.filters

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.GroupFootnote
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.SheetLeading
import dev.metalcated.mirador.design.SheetNavBar
import dev.metalcated.mirador.design.ThreadRowView
import dev.metalcated.mirador.design.engineColor
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.displayName
import dev.metalcated.mirador.model.FilterCount
import dev.metalcated.mirador.model.FilterForm
import dev.metalcated.mirador.model.labelColor
import dev.metalcated.mirador.model.labelNames

/** The mail a filter catches now, newest first, to look at only (iOS: CaughtMailView). */
@Composable
internal fun CaughtMailScreen(state: AppState, form: FilterForm, onBack: () -> Unit) {
    val caught = form.caught
    val rows = caught?.rows
    val count = (form.count as? FilterCount.Known)?.count ?: rows?.size ?: 0
    Column(Modifier.fillMaxSize()) {
        SheetNavBar(
            if (count >= FilterCount.MOST) "%,d+".format(FilterCount.MOST) else pluralStringResource(R.plurals.message_count, count, count),
            SheetLeading.Back, onBack,
        )
        if (caught != null && rows == null) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = MiradorTheme.colors.accent) }
        }
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), verticalArrangement = Arrangement.Top) {
            items(rows.orEmpty(), key = { it.id }) { row ->
                val labels = state.labelNames(row, form.accountId)
                ThreadRowView(row, onClick = null, accountId = form.accountId, labels = labels, labelDot = labels.firstOrNull()?.let { engineColor(state.labelColor(it, form.accountId)) })
            }
            val note = when {
                caught?.failed == true -> R.string.search_failed_in
                caught?.hasMore == true -> R.string.filters_newest
                else -> null
            }
            if (note != null) {
                item(key = "note") {
                    val name = state.account(form.accountId)?.displayName.orEmpty()
                    GroupFootnote(stringResource(note, name), Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                }
            }
        }
    }
}
