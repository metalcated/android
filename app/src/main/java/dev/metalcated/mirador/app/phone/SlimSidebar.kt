package dev.metalcated.mirador.app.phone

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.design.AccountAvatar
import dev.metalcated.mirador.design.FloatingChrome
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.SpaceUnreadDot
import dev.metalcated.mirador.design.selected
import dev.metalcated.mirador.design.tint
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.allInboxesUnread

/** What the slim sidebar's buttons do. */
class SlimSidebarActions(
    /** The sidebar with the mailboxes, out or back in. */
    val toggleSidebar: () -> Unit,
    /** All inboxes (null) or an account. */
    val pick: (accountId: String?) -> Unit,
    val addAccount: () -> Unit,
    val showMail: () -> Unit,
    val showCalendar: () -> Unit,
    val settings: () -> Unit,
)

/** The slim sidebar's measures (desktop: `rail.rs`), its buttons as large as a finger needs. */
object SlimSidebarMeasures {
    /** How wide it is, with the line at its side. */
    val width = 56.dp
    val item = 44.dp
    val face = 30.dp
    val glyph = 22.dp
    val gap = 2.dp
    /** Around the accounts in the group they share. */
    val groupPadding = 2.dp
    /** Between the accounts and mail and the calendar under them. */
    val groupGap = 14.dp
    /** Its corner at the page's side, under the status bar. */
    val corner = 20.dp
}

/**
 * The phone's slim sidebar (desktop: `rail.rs`; iOS: SlimSidebar): the button that slides out the
 * mailboxes, the accounts of the Space shown (every one's inbox, then each one's face, with a dot
 * while it holds unread mail, then + to add one), mail and the calendar, and Settings at its foot.
 * Held, each says its name.
 */
@Composable
fun SlimSidebar(state: AppState, showsCalendar: Boolean, isSidebarOut: Boolean, actions: SlimSidebarActions, modifier: Modifier = Modifier) {
    val colors = MiradorTheme.colors
    val title = stringResource(R.string.navigation_slim_sidebar)
    Box(
        modifier
            .width(SlimSidebarMeasures.width)
            .fillMaxHeight()
            // Under the status bar, whose clock its edge would cross.
            .statusBarsPadding()
            .slimSidebarPanel(colors.surfaceRaised, colors.borderSubtle)
            .semantics { paneTitle = title },
    ) {
        Column(
            Modifier.fillMaxHeight().width(SlimSidebarMeasures.width).navigationBarsPadding().padding(top = 6.dp, bottom = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Level with the lists' own bars.
            SlimButton(stringResource(if (isSidebarOut) R.string.hide_sidebar else R.string.show_sidebar), actions.toggleSidebar) {
                Icon(MiradorIcon.Sidebar, size = FloatingChrome.glyphSize, tint = if (isSidebarOut) colors.accent else colors.textPrimary)
            }
            Column(Modifier.weight(1f).padding(top = 10.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Accounts(state, showsCalendar, actions)
                Column(Modifier.padding(top = SlimSidebarMeasures.groupGap), verticalArrangement = Arrangement.spacedBy(SlimSidebarMeasures.gap)) {
                    Part(MiradorIcon.Mail, stringResource(R.string.sidebar_mail), !showsCalendar, actions.showMail)
                    Part(MiradorIcon.Calendar, stringResource(R.string.calendar_name), showsCalendar, actions.showCalendar)
                }
            }
            SlimButton(stringResource(R.string.settings), actions.settings) {
                Icon(MiradorIcon.Settings, size = SlimSidebarMeasures.glyph, tint = colors.textPrimary)
            }
        }
    }
}

/** What it sits on: round at the page's side, its line there and at its top, the others past the screen's edges. */
private fun Modifier.slimSidebarPanel(color: Color, line: Color) = drawWithCache {
    val stroke = 1.dp.toPx()
    val corner = CornerRadius(SlimSidebarMeasures.corner.toPx())
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val edge = Rect(
        left = if (isRtl) stroke / 2 else -2 * stroke,
        top = stroke / 2,
        right = if (isRtl) size.width + 2 * stroke else size.width - stroke / 2,
        bottom = size.height + 2 * stroke,
    )
    val panel = Path().apply {
        addRoundRect(RoundRect(edge, topLeft = if (isRtl) corner else CornerRadius.Zero, topRight = if (isRtl) CornerRadius.Zero else corner))
    }
    onDrawBehind {
        drawPath(panel, color)
        drawPath(panel, line, style = Stroke(stroke))
    }
}

/** The accounts in their group, scrolling where the screen is too short for them all; + stays under them. */
@Composable
private fun ColumnScope.Accounts(state: AppState, showsCalendar: Boolean, actions: SlimSidebarActions) {
    val colors = MiradorTheme.colors
    val accounts = state.spaceAccounts
    val several = accounts.size > 1
    val showsEvery = several && state.showsEveryAccount
    Column(
        Modifier
            .weight(1f, fill = false)
            .background(colors.surfaceHover, RoundedCornerShape(SlimSidebarMeasures.item / 2 + SlimSidebarMeasures.groupPadding))
            .padding(SlimSidebarMeasures.groupPadding),
        verticalArrangement = Arrangement.spacedBy(SlimSidebarMeasures.gap),
    ) {
        if (accounts.isNotEmpty()) {
            Column(
                Modifier.weight(1f, fill = false).clip(RoundedCornerShape(SlimSidebarMeasures.item / 2)).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(SlimSidebarMeasures.gap),
            ) {
                if (several) {
                    val isOn = showsEvery && !showsCalendar
                    SlimButton(stringResource(R.string.all_inboxes), { actions.pick(null) }, isSelected = isOn, unread = state.allInboxesUnread) {
                        Icon(MiradorIcon.Inbox, size = SlimSidebarMeasures.glyph, tint = if (isOn) colors.accent else colors.textPrimary)
                    }
                }
                for (account in accounts) {
                    SlimButton(
                        account.nickname.ifEmpty { account.email },
                        { actions.pick(account.id) },
                        // Not under every account's mailboxes, nor over the calendar.
                        isSelected = !showsEvery && !showsCalendar && account.id == state.accountId,
                        tint = account.tint,
                        unread = state.inboxUnread(account.id),
                    ) { AccountAvatar(account, size = SlimSidebarMeasures.face, initialsSize = 11f) }
                }
            }
        }
        SlimButton(stringResource(R.string.add_account), actions.addAccount) {
            Icon(MiradorIcon.Plus, size = FloatingChrome.glyphSize, tint = colors.textSecondary)
        }
    }
}

/** Mail or the calendar, lit while it is what shows. */
@Composable
private fun Part(icon: MiradorIcon, label: String, isShown: Boolean, onClick: () -> Unit) {
    val colors = MiradorTheme.colors
    SlimButton(label, onClick, isSelected = isShown) {
        Icon(icon, size = SlimSidebarMeasures.glyph, tint = if (isShown) colors.accent else colors.textPrimary)
    }
}

/**
 * A round button of the slim sidebar: lit while what it opens [isSelected] (null where it opens
 * nothing that stays), in an account's [tint] when it has one. Its [label] shows while it is held,
 * and is what TalkBack says, with how many are [unread].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlimButton(
    label: String,
    onClick: () -> Unit,
    isSelected: Boolean? = null,
    tint: Color? = null,
    unread: Int = 0,
    content: @Composable () -> Unit,
) {
    val colors = MiradorTheme.colors
    val spoken = if (unread > 0) pluralStringResource(R.plurals.spaces_item_unread, unread, label, unread) else label
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.End),
        tooltip = {
            PlainTooltip(containerColor = colors.textPrimary, contentColor = colors.bgList) { Text(label, style = MiradorTextStyle.Footnote.style) }
        },
        state = rememberTooltipState(),
    ) {
        Box(
            Modifier
                .size(SlimSidebarMeasures.item)
                .clip(CircleShape)
                .background(if (isSelected == true) colors.selected(tint) else Color.Transparent, CircleShape)
                .clickable(onClick = onClick)
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = spoken
                    if (isSelected != null) selected = isSelected
                },
            contentAlignment = Alignment.Center,
        ) {
            content()
            // Over the face's shoulder; the glyph of every account's inbox has it at the same place.
            if (unread > 0) {
                SpaceUnreadDot(muted = false, Modifier.align(Alignment.Center).offset(x = 11.dp, y = (-11).dp), ring = colors.surfaceRaised, size = 8.dp, stroke = 1.5.dp)
            }
        }
    }
}
