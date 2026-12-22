package com.snapspend.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.snapspend.app.ui.theme.LocalSnapPalette
import com.snapspend.app.ui.theme.SnapPalette
import com.snapspend.core.totals.CalendarAmount
import com.snapspend.core.totals.CalendarCell
import com.snapspend.core.totals.MONTH_NAMES
import com.snapspend.core.totals.WEEKDAY_INITIALS
import com.snapspend.core.totals.addMonths
import com.snapspend.core.totals.formatClock12
import com.snapspend.core.totals.from12Hour
import com.snapspend.core.totals.isSelectable
import com.snapspend.core.totals.minuteChoices
import com.snapspend.core.totals.monthAfter
import com.snapspend.core.totals.monthBefore
import com.snapspend.core.totals.monthGrid
import com.snapspend.core.totals.monthTitle
import com.snapspend.core.totals.to12Hour
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.ZoneId

enum class AlertButtonStyle {
    DEFAULT,
    SECONDARY,
    CANCEL,
    DESTRUCTIVE,
}

data class AlertButton(
    val text: String,
    val style: AlertButtonStyle = AlertButtonStyle.DEFAULT,
    val onPress: (() -> Unit)? = null,
)

data class DatePickerOptions(
    val value: String,
    val max: String? = null,
    val min: String? = null,
    val title: String? = null,
    /** Month (`2026-12`) to what was spent on each day its calendar page shows, below the dates (D138). */
    val dayAmounts: (suspend (String) -> Map<String, CalendarAmount>)? = null,
    val onPick: (String) -> Unit,
)

data class TimePickerOptions(
    val hour: Int,
    val minute: Int,
    val title: String? = null,
    val onPick: (Int, Int) -> Unit,
)

sealed interface DialogRequest {
    val id: Int

    data class Alert(
        override val id: Int,
        val title: String,
        val message: String?,
        val buttons: List<AlertButton>,
        val cancelable: Boolean,
        val onDismiss: (() -> Unit)?,
    ) : DialogRequest

    data class Date(
        override val id: Int,
        val options: DatePickerOptions,
    ) : DialogRequest

    data class Time(
        override val id: Int,
        val options: TimePickerOptions,
    ) : DialogRequest
}

object Dialogs {
    private var seq = 0
    private val _current = MutableStateFlow<DialogRequest?>(null)
    val current: StateFlow<DialogRequest?> = _current

    fun showAlert(
        title: String,
        message: String? = null,
        buttons: List<AlertButton>? = null,
        cancelable: Boolean = true,
        onDismiss: (() -> Unit)? = null,
    ) {
        _current.value =
            DialogRequest.Alert(
                id = ++seq,
                title = title,
                message = message,
                buttons = if (!buttons.isNullOrEmpty()) buttons else listOf(AlertButton("OK")),
                cancelable = cancelable,
                onDismiss = onDismiss,
            )
    }

    fun openDatePicker(options: DatePickerOptions) {
        _current.value = DialogRequest.Date(++seq, options)
    }

    fun openTimePicker(options: TimePickerOptions) {
        _current.value = DialogRequest.Time(++seq, options)
    }

    fun close(id: Int) {
        if (_current.value?.id == id) _current.value = null
    }

    fun dismiss(request: DialogRequest) {
        if (request is DialogRequest.Alert) {
            if (!request.cancelable) return
            close(request.id)
            val cancel = request.buttons.firstOrNull { it.style == AlertButtonStyle.CANCEL }
            if (cancel != null) {
                cancel.onPress?.invoke()
            } else {
                request.onDismiss?.invoke()
            }
            return
        }
        close(request.id)
    }
}

@Composable
fun DialogHost() {
    val request by Dialogs.current.collectAsState()
    val current = request ?: return
    val c = LocalSnapPalette.current
    BackHandler(enabled = true) { Dialogs.dismiss(current) }
    val close = { Dialogs.close(current.id) }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { Dialogs.dismiss(current) },
                ).padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(c.card)
                    .border(0.5.dp, c.border, RoundedCornerShape(24.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
        ) {
            when (current) {
                is DialogRequest.Alert ->
                    AlertBody(
                        request = current,
                        close = close,
                        c = c,
                    )
                is DialogRequest.Date ->
                    CalendarBody(
                        key = current.id,
                        options = current.options,
                        close = close,
                        c = c,
                    )
                is DialogRequest.Time ->
                    TimeBody(
                        key = current.id,
                        options = current.options,
                        close = close,
                        c = c,
                    )
            }
        }
    }
}

@Composable
private fun AlertBody(
    request: DialogRequest.Alert,
    close: () -> Unit,
    c: SnapPalette,
) {
    val stacked = request.buttons.size > 2 || request.buttons.any { it.text.length > 14 }

    fun quiet(b: AlertButton): Boolean = b.style == AlertButtonStyle.CANCEL || b.style == AlertButtonStyle.SECONDARY
    val choices = request.buttons.count { !quiet(it) && it.style != AlertButtonStyle.DESTRUCTIVE } > 1
    val ordered =
        if (stacked) {
            request.buttons.filter { !quiet(it) } + request.buttons.filter(::quiet)
        } else {
            request.buttons.filter(::quiet) + request.buttons.filter { !quiet(it) }
        }
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SnapText(
            text = request.title,
            color = c.text,
            fontSize = 20f,
            fontWeight = 600,
        )
        if (!request.message.isNullOrEmpty()) {
            SnapText(
                text = request.message,
                color = c.muted,
                fontSize = 15f,
                lineHeight = 22f,
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (stacked) 10.dp else 0.dp),
            horizontalAlignment = if (stacked) Alignment.End else Alignment.End,
        ) {
            if (stacked) {
                for (button in ordered) {
                    DialogButton(
                        label = button.text,
                        tone =
                            when {
                                button.style == AlertButtonStyle.CANCEL ||
                                    button.style == AlertButtonStyle.SECONDARY -> DialogTone.PLAIN
                                button.style == AlertButtonStyle.DESTRUCTIVE -> DialogTone.DANGER
                                choices -> DialogTone.CHOICE
                                else -> DialogTone.PRIMARY
                            },
                        grow = true,
                        c = c,
                        onPress = {
                            close()
                            button.onPress?.invoke()
                        },
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (button in ordered) {
                        DialogButton(
                            label = button.text,
                            tone =
                                when {
                                    button.style == AlertButtonStyle.CANCEL ||
                                        button.style == AlertButtonStyle.SECONDARY -> DialogTone.PLAIN
                                    button.style == AlertButtonStyle.DESTRUCTIVE -> DialogTone.DANGER
                                    choices -> DialogTone.CHOICE
                                    else -> DialogTone.PRIMARY
                                },
                            c = c,
                            onPress = {
                                close()
                                button.onPress?.invoke()
                            },
                        )
                    }
                }
            }
        }
    }
}

private enum class DialogTone {
    PRIMARY,
    DANGER,
    PLAIN,
    CHOICE,
}

@Composable
private fun DialogButton(
    label: String,
    tone: DialogTone,
    onPress: () -> Unit,
    c: SnapPalette,
    grow: Boolean = false,
    disabled: Boolean = false,
) {
    val bg =
        when (tone) {
            DialogTone.PRIMARY -> c.primary
            DialogTone.DANGER -> c.error
            else -> c.field
        }
    val fg =
        when (tone) {
            DialogTone.PLAIN -> c.text
            DialogTone.CHOICE -> c.link
            DialogTone.PRIMARY -> c.onPrimary
            else -> Color.White
        }
    Box(
        modifier =
            (if (grow) Modifier.fillMaxWidth() else Modifier.widthIn(min = 88.dp))
                .height(46.dp)
                .clip(RoundedCornerShape(23.dp))
                .background(bg)
                .alpha(if (disabled) 0.5f else 1f)
                .clickable(enabled = !disabled, role = Role.Button, onClick = onPress)
                .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        SnapText(
            text = label,
            color = fg,
            fontSize = 15f,
            fontWeight = 600,
        )
    }
}

@Composable
private fun CalendarBody(
    key: Int,
    options: DatePickerOptions,
    close: () -> Unit,
    c: SnapPalette,
) {
    val today = LocalDate.now(ZoneId.of("Europe/Budapest")).toString()
    var month by remember(key) { mutableStateOf(options.value.take(7)) }
    var choosingMonth by remember(key) { mutableStateOf(false) }
    var year by remember(key) { mutableIntStateOf(options.value.take(4).toIntOrNull() ?: 2026) }
    val grid = remember(month) { monthGrid(month) }
    val withAmounts = options.dayAmounts != null
    // Read in the background; until then the last page's amounts stay, which are by date and so still right.
    var amounts by remember(key) { mutableStateOf(emptyMap<String, CalendarAmount>()) }
    LaunchedEffect(key, month) { amounts = options.dayAmounts?.invoke(month).orEmpty() }
    val prevDisabled = monthBefore(addMonths(month, -1), options.min)
    val nextDisabled = monthAfter(addMonths(month, 1), options.max)
    val todayAllowed = isSelectable(today, options.min, options.max)

    fun pick(iso: String) {
        close()
        options.onPick(iso)
    }
    Column(modifier = Modifier.padding(horizontal = if (withAmounts) 14.dp else 20.dp, vertical = 20.dp)) {
        if (!options.title.isNullOrEmpty()) {
            SnapText(
                text = options.title,
                color = c.muted,
                fontSize = 13f,
                fontWeight = 500,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clickable(
                            role = Role.Button,
                            onClick = {
                                year = month.take(4).toIntOrNull() ?: 2026
                                choosingMonth = !choosingMonth
                            },
                        ).semantics {
                            contentDescription =
                                if (choosingMonth) {
                                    "Back to days"
                                } else {
                                    "${monthTitle(month)}. Choose month"
                                }
                        },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SnapText(
                    text = if (choosingMonth) year.toString() else monthTitle(month),
                    color = c.text,
                    fontSize = 20f,
                    fontWeight = 600,
                )
                MaterialSymbol(
                    name = if (choosingMonth) "expand_less" else "expand_more",
                    tint = c.muted,
                    size = 22.dp,
                )
            }
            ArrowButton(
                icon = "chevron_left",
                label = if (choosingMonth) "Previous year" else "Previous month",
                disabled =
                    if (choosingMonth) {
                        monthBefore("${year - 1}-12", options.min)
                    } else {
                        prevDisabled
                    },
                c = c,
                onPress = {
                    if (choosingMonth) year -= 1 else month = addMonths(month, -1)
                },
            )
            ArrowButton(
                icon = "chevron_right",
                label = if (choosingMonth) "Next year" else "Next month",
                disabled =
                    if (choosingMonth) {
                        monthAfter("${year + 1}-01", options.max)
                    } else {
                        nextDisabled
                    },
                c = c,
                onPress = {
                    if (choosingMonth) year += 1 else month = addMonths(month, 1)
                },
            )
        }
        if (choosingMonth) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
            ) {
                for (row in MONTH_NAMES.withIndex().chunked(3)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for ((index, name) in row) {
                            val m = "$year-${(index + 1).toString().padStart(2, '0')}"
                            val disabled = monthAfter(m, options.max) || monthBefore(m, options.min)
                            val selected = m == month
                            Box(
                                modifier =
                                    Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) c.primary else Color.Transparent)
                                        .let { base ->
                                            if (!selected && m == today.take(7)) {
                                                base.border(1.5.dp, c.primary, RoundedCornerShape(12.dp))
                                            } else {
                                                base
                                            }
                                        }.alpha(if (disabled) 0.3f else 1f)
                                        .clickable(enabled = !disabled, role = Role.Button) {
                                            month = m
                                            choosingMonth = false
                                        }.semantics {
                                            contentDescription = "$name $year"
                                        },
                                contentAlignment = Alignment.Center,
                            ) {
                                SnapText(
                                    text = name.take(3),
                                    color = if (selected) c.onPrimary else c.text,
                                    fontSize = 15f,
                                    fontWeight = 500,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // On a low screen (landscape) the dates scroll, so the buttons stay in view.
            BoxWithConstraints(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                val available = maxWidth
                // With amounts every date is a square, as wide as the dialog has room for.
                val cell = if (withAmounts) (available - 24.dp) / 7 else minOf(44.dp, (available - 32.dp) / 7)
                val gap = (available - cell * 7) / 6
                Column(verticalArrangement = Arrangement.spacedBy(if (withAmounts) gap else 0.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        WEEKDAY_INITIALS.forEachIndexed { i, d ->
                            SnapText(
                                text = d,
                                modifier = Modifier.width(cell).padding(bottom = 4.dp),
                                color = if (i >= 5) c.warn else c.muted,
                                fontSize = 12f,
                                fontWeight = 600,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    for (week in grid) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                        ) {
                            for (d in week) {
                                DayCell(
                                    day = d,
                                    width = cell,
                                    height = if (withAmounts) maxOf(cell, MIN_SQUARE_HEIGHT) else cell,
                                    enabled = isSelectable(d.iso, options.min, options.max),
                                    selected = d.iso == options.value,
                                    isToday = d.iso == today,
                                    square = withAmounts,
                                    amount = amounts[d.iso],
                                    c = c,
                                    onPick = { pick(d.iso) },
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = if (withAmounts) 16.dp else 8.dp),
            horizontalArrangement = Arrangement.Start,
        ) {
            DialogButton(
                label = "Today",
                tone = DialogTone.PLAIN,
                disabled = !todayAllowed,
                onPress = { pick(today) },
                c = c,
            )
            Spacer(modifier = Modifier.weight(1f))
            DialogButton(
                label = "Cancel",
                tone = DialogTone.PLAIN,
                onPress = close,
                c = c,
            )
        }
    }
}

/** A date in the calendar: a circle, or a square with what was spent that day in it (D138, D139). */
@Composable
private fun DayCell(
    day: CalendarCell,
    width: Dp,
    height: Dp,
    enabled: Boolean,
    selected: Boolean,
    isToday: Boolean,
    square: Boolean,
    amount: CalendarAmount?,
    c: SnapPalette,
    onPick: () -> Unit,
) {
    val shape = if (square) RoundedCornerShape(10.dp) else CircleShape
    val line =
        when {
            selected -> null
            isToday -> BorderStroke(if (square) 2.dp else 1.5.dp, c.primary)
            square -> BorderStroke(1.dp, c.dateLine)
            else -> null
        }
    val density = LocalDensity.current
    // The square doesn't grow with a large font setting, so its text only grows as far as it fits.
    val fitted = if (square) Density(density.density, minOf(density.fontScale, MAX_SQUARE_FONT_SCALE)) else density
    CompositionLocalProvider(LocalDensity provides fitted) {
        Column(
            modifier =
                Modifier
                    .size(width, height)
                    .alpha(if (!enabled) 0.3f else 1f)
                    .clip(shape)
                    .background(if (selected) c.primary else Color.Transparent)
                    .let { base -> if (line != null) base.border(line, shape) else base }
                    .clickable(enabled = enabled, role = Role.Button, onClick = onPick)
                    .semantics {
                        contentDescription =
                            "${day.day} ${monthTitle(day.iso.take(7))}" +
                            (if (isToday) ", today" else "") +
                            (if (amount != null) ", spent ${amount.spoken}" else "")
                    },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            SnapText(
                text = day.day.toString(),
                color =
                    when {
                        selected -> c.onPrimary
                        !day.inMonth -> c.muted
                        isToday -> c.primary
                        else -> c.text
                    },
                fontSize = 15f,
                lineHeight = if (square) 19f else null,
                fontWeight = if (selected || isToday) 600 else 400,
            )
            if (square) {
                // Also without an amount, so all dates are at the same height.
                Box(
                    modifier = Modifier.fillMaxWidth().height(15.dp).padding(horizontal = if (width < MIN_SQUARE_HEIGHT) 1.dp else 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (amount != null) {
                        SnapText(
                            text = amount.text,
                            color = if (selected) c.onPrimary else c.muted,
                            fontSize = 10f,
                            fontWeight = 500,
                            letterSpacing = 0f,
                            lineHeight = 12f,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            autoShrink = true,
                        )
                    }
                }
            }
        }
    }
}

private const val MAX_SQUARE_FONT_SCALE = 1.15f

/** The date and its amount at [MAX_SQUARE_FONT_SCALE]; a narrow screen's squares are higher than wide. */
private val MIN_SQUARE_HEIGHT = 38.dp

@Composable
private fun ArrowButton(
    icon: String,
    label: String,
    disabled: Boolean,
    onPress: () -> Unit,
    c: SnapPalette,
) {
    Box(
        modifier =
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .alpha(if (disabled) 0.3f else 1f)
                .clickable(enabled = !disabled, role = Role.Button, onClick = onPress)
                .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        MaterialSymbol(
            name = icon,
            tint = c.text,
            size = 24.dp,
        )
    }
}

private val HOURS_12 = listOf(12, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeBody(
    key: Int,
    options: TimePickerOptions,
    close: () -> Unit,
    c: SnapPalette,
) {
    var hour by remember(key) { mutableIntStateOf(options.hour) }
    var minute by remember(key) { mutableIntStateOf(options.minute) }
    val minutes = remember(options.minute) { minuteChoices(options.minute) }
    Column(modifier = Modifier.padding(20.dp)) {
        if (!options.title.isNullOrEmpty()) {
            SnapText(
                text = options.title,
                color = c.muted,
                fontSize = 13f,
                fontWeight = 500,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        SnapText(
            text = formatClock12(hour, minute),
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            color = c.text,
            fontSize = 48f,
            fontWeight = 600,
            textAlign = TextAlign.Center,
        )
        SnapText(
            text = "Hour",
            color = c.muted,
            fontSize = 13f,
            fontWeight = 500,
            modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HOURS_12.forEach { h12 ->
                PickerChip(
                    label = h12.toString(),
                    selected = h12 == to12Hour(hour).hour12,
                    accessibilityLabel = "$h12 o'clock",
                    c = c,
                    onPress = { hour = from12Hour(h12, to12Hour(hour).pm) },
                )
            }
        }
        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (half in listOf("AM", "PM")) {
                PickerChip(
                    label = half,
                    selected = (half == "PM") == to12Hour(hour).pm,
                    accessibilityLabel = half,
                    c = c,
                    onPress = { hour = from12Hour(to12Hour(hour).hour12, half == "PM") },
                )
            }
        }
        SnapText(
            text = "Minute",
            color = c.muted,
            fontSize = 13f,
            fontWeight = 500,
            modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (m in minutes) {
                PickerChip(
                    label = ":${m.toString().padStart(2, '0')}",
                    selected = m == minute,
                    accessibilityLabel = "$m minutes",
                    c = c,
                    onPress = { minute = m },
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
        ) {
            DialogButton(label = "Cancel", tone = DialogTone.PLAIN, onPress = close, c = c)
            DialogButton(
                label = "Set",
                tone = DialogTone.PRIMARY,
                onPress = {
                    close()
                    options.onPick(hour, minute)
                },
                c = c,
            )
        }
    }
}

@Composable
private fun PickerChip(
    label: String,
    selected: Boolean,
    accessibilityLabel: String,
    c: SnapPalette,
    onPress: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (selected) c.primary else c.field)
                .clickable(role = Role.RadioButton, onClick = onPress)
                .semantics { contentDescription = accessibilityLabel }
                .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        SnapText(
            text = label,
            color = if (selected) c.onPrimary else c.text,
            fontSize = 13f,
            fontWeight = 600,
        )
    }
}
