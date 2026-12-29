package dev.metalcated.mirador.features.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.metalcated.mirador.R
import dev.metalcated.mirador.core.CalendarMailLogin
import dev.metalcated.mirador.core.EventRow
import dev.metalcated.mirador.design.FloatingChrome
import dev.metalcated.mirador.design.GlassIconButton
import dev.metalcated.mirador.design.Icon
import dev.metalcated.mirador.design.MiradorIcon
import dev.metalcated.mirador.design.MiradorTextStyle
import dev.metalcated.mirador.design.MiradorTheme
import dev.metalcated.mirador.design.PrimaryButton
import dev.metalcated.mirador.design.SearchField
import dev.metalcated.mirador.design.SegmentedControl
import dev.metalcated.mirador.design.glass
import dev.metalcated.mirador.model.AppModel
import dev.metalcated.mirador.model.AppState
import dev.metalcated.mirador.model.CalendarState
import dev.metalcated.mirador.model.CalendarView
import dev.metalcated.mirador.model.calendarShown
import dev.metalcated.mirador.model.days
import dev.metalcated.mirador.model.id
import dev.metalcated.mirador.model.monthGrid
import dev.metalcated.mirador.model.openEvent
import dev.metalcated.mirador.model.searchCalendar
import dev.metalcated.mirador.model.setCalendarView
import dev.metalcated.mirador.model.showCalendars
import dev.metalcated.mirador.model.showDay
import dev.metalcated.mirador.model.showLaterEvents
import dev.metalcated.mirador.model.showToday
import dev.metalcated.mirador.model.startEvent
import dev.metalcated.mirador.model.weekStart
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.drop

/**
 * The calendar (desktop: `pane.rs`): the months, days or a list of what is planned, a swipe from
 * one to the next, and the buttons over them. [isWide] is the tablet's and the foldable's: months
 * with the events in them, a whole week of hours, and New event in the bar; the phone's months
 * have dots over the day's list, three days of hours, and New event in the tab bar, as the
 * foldable's is ([hasNewEvent]). [leading] comes before the bar's first button (Show sidebar).
 */
@Composable
fun CalendarScreen(
    model: AppModel,
    state: AppState,
    bottomInset: Dp,
    isWide: Boolean,
    hasNewEvent: Boolean = isWide,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = MiradorTheme.colors
    val calendar = state.calendar
    val clock = rememberCalendarClock()
    var searching by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { model.calendarShown() }
    fun closeSearch() {
        searching = false
        model.searchCalendar("")
    }
    BackHandler(searching) { closeSearch() }

    BoxWithConstraints(Modifier.fillMaxSize().background(colors.bgList).statusBarsPadding()) {
        // The views fit beside the title, or go under it: always on a phone, and on an opened foldable.
        val isOneBar = isWide && maxWidth >= ONE_BAR
        Column(Modifier.fillMaxSize()) {
            // What the bar's buttons leave the title.
            val buttons = 3 + (if (hasNewEvent) 1 else 0) + (if (leading != null) 1 else 0)
            val room = this@BoxWithConstraints.maxWidth - FloatingChrome.margin * 2 - (FloatingChrome.itemSize + FloatingChrome.itemGap) * buttons
            val title = titleOf(calendar, isWide, clock, isShort = !isWide && (room < TITLE_ROOM || LocalDensity.current.fontScale > 1.15f))
            val status = when {
                calendar.isSyncing && calendar.syncs -> stringResource(R.string.calendar_syncing)
                isWide && calendar.syncs -> calendar.list?.updatedMs?.let { stringResource(R.string.calendar_updated, clock.time(it)) }
                else -> null
            }
            val search = @Composable {
                GlassIconButton(
                    if (searching) MiradorIcon.X else MiradorIcon.Search,
                    stringResource(if (searching) R.string.search_clear else R.string.calendar_find),
                    { if (searching) closeSearch() else searching = true },
                )
            }
            val today = @Composable { TodayButton(calendar.today, clock) { model.showToday() } }
            val calendars = @Composable { GlassIconButton(MiradorIcon.Layers, stringResource(R.string.calendar_calendars), { model.showCalendars() }) }
            val views = CalendarView.entries.map { it to it.title(isWide) }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = FloatingChrome.margin).padding(top = 6.dp, bottom = if (isOneBar) 6.dp else 10.dp),
                horizontalArrangement = Arrangement.spacedBy(FloatingChrome.itemGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading?.invoke()
                // Centred, a month would be cut: the phone's three buttons are all after it.
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                    Text(title, style = MiradorTextStyle.Headline.style, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (status != null) Text(status.uppercase(), style = MiradorTextStyle.Overline.style, color = colors.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (isOneBar) SegmentedControl(views, calendar.view, { model.setCalendarView(it) }, Modifier.widthIn(max = 380.dp))
                search()
                calendars()
                today()
                if (hasNewEvent) GlassIconButton(MiradorIcon.Plus, stringResource(R.string.calendar_new_event), { model.startEvent() }, tint = colors.accent)
            }
            if (!isOneBar && !searching) {
                SegmentedControl(views, calendar.view, { model.setCalendarView(it) }, Modifier.padding(horizontal = FloatingChrome.margin).padding(bottom = 10.dp))
            }
            if (searching) {
                Search(model, calendar, clock, bottomInset)
                return@Column
            }
            if (calendar.isEmpty) {
                NoCalendars(model, calendar.offers, Modifier.weight(1f).padding(bottom = bottomInset)) { model.showCalendars() }
                return@Column
            }
            when (calendar.view) {
                CalendarView.Month -> Months(model, calendar, clock, isWide, bottomInset)
                CalendarView.Week -> Days(model, calendar, clock, if (isWide) 7 else 3, bottomInset)
                CalendarView.Day -> Days(model, calendar, clock, 1, bottomInset)
                CalendarView.Agenda -> AgendaView(
                    calendar, clock, bottomInset,
                    onOpen = { model.openEvent(it) },
                    onLater = { model.showLaterEvents() },
                )
            }
        }
    }
}

/** What a month's full name takes on a phone, "September 2026": "Sep 2026" with less, or with large text, which would cut it. */
private val TITLE_ROOM = 136.dp

/** The narrowest window with the views beside the title. */
private val ONE_BAR = 740.dp

@Composable
private fun titleOf(calendar: CalendarState, isWide: Boolean, clock: CalendarClock, isShort: Boolean): String {
    val first = if (isWide && calendar.view == CalendarView.Week) weekStart(calendar.day, clock.firstWeekday) else calendar.day
    return when {
        isShort -> clock.shortMonthYear(first)
        calendar.view == CalendarView.Week -> monthsTitle(first, first.plusDays(if (isWide) 6 else 2), clock)
        else -> clock.month(YearMonth.from(first))
    }
}

/** Back to today, its number on it. */
@Composable
private fun TodayButton(today: LocalDate, clock: CalendarClock, onClick: () -> Unit) {
    val label = stringResource(R.string.calendar_today) + ", " + clock.day(today)
    Box(
        Modifier
            .size(FloatingChrome.itemSize)
            .glass()
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = label
                role = Role.Button
                onClick { onClick(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(today.dayOfMonth.toString(), style = MiradorTextStyle.SubheadMedium.style, color = MiradorTheme.colors.accent)
    }
}

/** No calendar yet: what the calendar is for, and the way to add one. */
@Composable
private fun NoCalendars(model: AppModel, offers: List<CalendarMailLogin>, modifier: Modifier, onAdd: () -> Unit) {
    val colors = MiradorTheme.colors
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        for (offer in offers) OfferCard(model, offer, Modifier.widthIn(max = 420.dp).padding(bottom = 28.dp))
        Icon(MiradorIcon.Calendar, size = 40.dp, tint = colors.accent)
        Text(
            stringResource(R.string.calendar_empty_title),
            style = MiradorTextStyle.Title.style, color = colors.textPrimary, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp).semantics { heading() },
        )
        Text(
            stringResource(R.string.calendar_empty_body),
            style = MiradorTextStyle.Subhead.style, color = colors.textSecondary, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp).widthIn(max = 420.dp),
        )
        PrimaryButton(stringResource(R.string.calendar_add), onAdd, Modifier.widthIn(max = 320.dp))
    }
}

// Pages

/** The page in the middle: as many before it as after. */
private const val MIDDLE = 6_000

/**
 * A pager whose pages are stretches of days: [pageOf] a day, and the day a page brings in front
 * ([dayOf]). A swipe moves the calendar's day, and Today or another day picked moves the pager.
 */
@Composable
private fun rememberDayPager(day: LocalDate, pageOf: (LocalDate) -> Int, dayOf: (Int) -> LocalDate, onDay: (LocalDate) -> Unit): PagerState {
    val pager = rememberPagerState(initialPage = pageOf(day)) { 2 * MIDDLE }
    val shown by rememberUpdatedState(day)
    val page by rememberUpdatedState(pageOf)
    val first by rememberUpdatedState(dayOf)
    LaunchedEffect(day) {
        val wanted = page(day)
        when {
            pager.settledPage == wanted && !pager.isScrollInProgress -> Unit
            kotlin.math.abs(pager.currentPage - wanted) == 1 -> pager.animateScrollToPage(wanted)
            else -> pager.scrollToPage(wanted)
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { settled ->
            if (page(shown) != settled) onDay(first(settled))
        }
    }
    return pager
}

@Composable
private fun Months(model: AppModel, calendar: CalendarState, clock: CalendarClock, isWide: Boolean, bottomInset: Dp) {
    val anchor = remember { YearMonth.from(calendar.day) }
    fun month(page: Int): YearMonth = anchor.plusMonths((page - MIDDLE).toLong())
    val pager = rememberDayPager(
        calendar.day,
        pageOf = { MIDDLE + ChronoUnit.MONTHS.between(anchor, YearMonth.from(it)).toInt() },
        // A month swiped to: today in its own month, else its first day.
        dayOf = { page -> month(page).let { if (it == YearMonth.from(calendar.today)) calendar.today else it.atDay(1) } },
        onDay = { model.showDay(it) },
    )
    if (isWide) {
        HorizontalPager(pager, Modifier.fillMaxSize().padding(bottom = bottomInset), key = { it }) { page ->
            WideMonth(
                month(page), calendar, clock,
                onOpen = { model.openEvent(it) },
                onDay = { model.showDay(it, CalendarView.Day) },
                onNew = { model.startEvent(it.atTime(9, 0)) },
            )
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        HorizontalPager(pager, key = { it }, verticalAlignment = Alignment.Top) { page ->
            MonthOfDots(month(page), calendar, clock) { model.showDay(it) }
        }
        DayList(calendar, calendar.day, clock, bottomInset, Modifier.weight(1f)) { model.openEvent(it) }
    }
}

@Composable
private fun Days(model: AppModel, calendar: CalendarState, clock: CalendarClock, count: Int, bottomInset: Dp) {
    // Another count is another set of pages, from the day in front.
    key(count) {
        val anchor = remember { if (count == 7) weekStart(calendar.day, clock.firstWeekday) else calendar.day }
        fun first(page: Int): LocalDate = anchor.plusDays((page - MIDDLE).toLong() * count)
        val pager = rememberDayPager(
            calendar.day,
            pageOf = { MIDDLE + Math.floorDiv(ChronoUnit.DAYS.between(anchor, it), count.toLong()).toInt() },
            dayOf = { page -> first(page) },
            onDay = { model.showDay(it) },
        )
        // One scroll for every page, so the hours stay where they are from day to day.
        val hours = rememberScrollState()
        HoursScroll(hours, calendar)
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { it }) { page ->
            val from = first(page)
            HoursView(
                List(count) { from.plusDays(it.toLong()) }, calendar, clock, hours, bottomInset,
                onOpen = { model.openEvent(it) },
                onDay = { if (count > 1) model.showDay(it, CalendarView.Day) },
                onNew = { start, allDay -> model.startEvent(start, allDay) },
            )
        }
    }
}

// Search

@Composable
private fun Search(model: AppModel, calendar: CalendarState, clock: CalendarClock, bottomInset: Dp) {
    val colors = MiradorTheme.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    SearchField(
        value = calendar.query,
        onValueChange = { model.searchCalendar(it) },
        placeholder = stringResource(R.string.calendar_find),
        clearLabel = stringResource(R.string.search_clear),
        focusRequester = focus,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
    )
    val found = calendar.found ?: return
    if (found.isEmpty()) {
        Text(
            stringResource(R.string.calendar_found_nothing, calendar.query),
            style = MiradorTextStyle.Subhead.style, color = colors.textTertiary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset)) {
        items(found, key = EventRow::id) { event -> EventLine(event, event.days().start, clock, showsDay = true) { model.openEvent(event) } }
    }
}

/** The six weeks drawn for a month: shared with the wide month and the tests of its height. */
internal fun weeksOf(month: YearMonth, clock: CalendarClock): List<List<LocalDate>> = monthGrid(month, clock.firstWeekday).chunked(7)
