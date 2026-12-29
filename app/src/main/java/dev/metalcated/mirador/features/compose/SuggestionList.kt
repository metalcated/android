package dev.metalcated.mirador.features.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.Authenticity
import dev.metalcated.mirador.core.Person
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PersonRow
import dev.metalcated.mirador.design.RowDivider
import dev.metalcated.mirador.design.matching

/**
 * Who to send to, for what is typed (13 · Compose · Suggestions): the best first, highlighted,
 * the typed part of each name in Medium, each with their picture as far as their mail on this
 * phone was vouched for ([vouched]). (iOS: SuggestionList.)
 */
@Composable
fun SuggestionList(
    people: List<Person>,
    typed: String,
    vouched: (String) -> Authenticity,
    pick: (Person) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiradorTheme.colors
    val label = stringResource(R.string.suggestions)
    Column(modifier.fillMaxWidth().semantics { contentDescription = label }) {
        people.forEachIndexed { index, person ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(if (index == 0) colors.surfaceSelected else Color.Transparent)
                    .clickable(role = Role.Button) { pick(person) },
            ) {
                PersonRow(
                    name = person.name,
                    address = person.address,
                    title = matching(person.name.ifEmpty { person.address }, typed),
                    authenticity = vouched(person.address),
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                // Edge to edge, as the field lines above and below.
                RowDivider(Modifier.align(Alignment.TopStart))
            }
        }
    }
}
