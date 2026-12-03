package com.worktime.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

val SundayRed = Color(0xFFD32F2F)
val SaturdayBlue = Color(0xFF1565C0)

/** 기본근무는 파랑, 잔업(추가근무)은 빨강 */
val BaseBlue = Color(0xFF1747A6)
val OvertimeRed = Color(0xFFD32F2F)
val TotalGreen = Color(0xFF1B7F3B)
val LeaveTeal = Color(0xFF00838F)
val VacationBrown = Color(0xFF6D4C41)
val HolidayRed = Color(0xFFD32F2F)
val LocationSlate = Color(0xFF37474F)

fun ExtraWork.color(): Color = OvertimeRed

/** 입력 화면에서 비슷한 항목끼리 묶는 그룹과 색 */
enum class WorkGroup(val label: String, val color: Color) {
    SHORT("점심·조출", Color(0xFF2E7D32)),
    OT("잔업", Color(0xFFE65100)),
    EARLY_OT("조출+잔업", Color(0xFFC62828)),
    CAN("캔 작업", Color(0xFF6A1B9A)),
    SPECIAL("야간·휴일", Color(0xFF00695C)),
    CUSTOM("직접 입력", Color(0xFF5D4037)),
}

fun ExtraWork.group(): WorkGroup = when (this) {
    ExtraWork.LUNCH_SHIFT, ExtraWork.EARLY -> WorkGroup.SHORT
    ExtraWork.OVERTIME_1, ExtraWork.OVERTIME -> WorkGroup.OT
    ExtraWork.EARLY_OVERTIME_1, ExtraWork.EARLY_OVERTIME -> WorkGroup.EARLY_OT
    ExtraWork.CAN_OVERTIME, ExtraWork.EARLY_CAN -> WorkGroup.CAN
    ExtraWork.NIGHT, ExtraWork.NIGHT_4, ExtraWork.HOLIDAY_WORK -> WorkGroup.SPECIAL
    ExtraWork.EXTRA_OT -> WorkGroup.CUSTOM
}

fun dayColor(date: LocalDate): Color = when (date.dayOfWeek) {
    DayOfWeek.SUNDAY -> SundayRed
    DayOfWeek.SATURDAY -> SaturdayBlue
    else -> Color.Unspecified
}

@Composable
fun MonthHeader(month: YearMonth, onPrev: () -> Unit, onNext: () -> Unit, onToday: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TextButton(onClick = onPrev) { Text("◀", fontSize = 18.sp) }
        Text(
            "${month.year}년 ${month.monthValue}월",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable { onToday() },
        )
        TextButton(onClick = onNext) { Text("▶", fontSize = 18.sp) }
    }
}

@Composable
fun CalendarScreen(vm: WorkViewModel) {
    val month = vm.month
    val records = vm.records
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    val today = LocalDate.now()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 6.dp)
    ) {
        MonthHeader(month, vm::prevMonth, vm::nextMonth, vm::thisMonth)

        // 기본근무 시간 + 색 안내
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("기본근무 ${formatHours(BASE_HOURS)}", fontWeight = FontWeight.Bold, color = BaseBlue, fontSize = 16.sp)
            Text("  $BASE_TIME_TEXT", color = Color.Gray, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("■", color = BaseBlue.copy(alpha = 0.35f), fontSize = 12.sp)
            Text(" 기본  ", fontSize = 12.sp)
            Text("■", color = OvertimeRed, fontSize = 12.sp)
            Text(" 추가시간", fontSize = 12.sp)
        }
        HorizontalDivider(Modifier.padding(bottom = 6.dp))

        // 요일 헤더
        Row(Modifier.fillMaxWidth()) {
            listOf("일", "월", "화", "수", "목", "금", "토").forEachIndexed { i, d ->
                Text(
                    d,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold,
                    color = when (i) {
                        0 -> SundayRed
                        6 -> SaturdayBlue
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
        Spacer(Modifier.height(4.dp))

        // 날짜 칸
        val offset = month.atDay(1).dayOfWeek.value % 7 // 일요일 = 0
        val days = month.lengthOfMonth()
        val rows = (offset + days + 6) / 7
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                for (c in 0 until 7) {
                    val day = r * 7 + c - offset + 1
                    if (day in 1..days) {
                        val date = month.atDay(day)
                        DayCell(
                            date = date,
                            record = records[date],
                            isToday = date == today,
                            modifier = Modifier.weight(1f),
                            onClick = { editing = date },
                        )
                    } else {
                        Spacer(
                            Modifier
                                .weight(1f)
                                .height(CELL_HEIGHT)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        MonthTotalCard(Summary.of(vm.recordsOf(month)))
        Text(
            "날짜를 누르면 근무를 입력·수정할 수 있어요. 월 제목을 누르면 이번 달로 이동해요.",
            style = MaterialTheme.typography.bodySmall,
            color = Color.Gray,
            modifier = Modifier.padding(8.dp),
        )
    }

    editing?.let { date ->
        DayEditDialog(
            date = date,
            existing = records[date],
            onDismiss = { editing = null },
            onSave = { vm.save(it) },
            onDelete = { vm.delete(date); editing = null },
        )
    }
}

private val CELL_HEIGHT = 86.dp

@Composable
fun DayCell(
    date: LocalDate,
    record: DayRecord?,
    isToday: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    val holiday = Holidays.of(date)
    val bg = when {
        record == null && holiday != null -> Color(0xFFFFF1F1)
        record == null -> Color.White
        record.totalHours == 0.0 -> Color(0xFFEEEEEE)
        else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    }
    Column(
        modifier
            .heightIn(min = CELL_HEIGHT)
            .fillMaxHeight()
            .padding(2.dp)
            .clip(shape)
            .background(bg)
            .border(
                width = if (isToday) 2.dp else 0.5.dp,
                color = if (isToday) MaterialTheme.colorScheme.primary else Color(0xFFDDDDDD),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "${date.dayOfMonth}",
            fontSize = 13.sp,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
            color = if (holiday != null) HolidayRed else dayColor(date).orIfUnspecified(MaterialTheme.colorScheme.onSurface),
        )
        if (holiday != null) {
            Text(holiday.first, fontSize = 9.sp, color = HolidayRed, fontWeight = FontWeight.Bold, maxLines = 1, lineHeight = 11.sp)
        }
        if (record != null) {
            if (record.totalHours == 0.0) {
                val lv = record.leave
                if (lv != null) Text(lv.short, fontSize = 11.sp, color = if (lv.annual) LeaveTeal else VacationBrown, fontWeight = FontWeight.Bold, maxLines = 1)
                else if (holiday == null) Text("휴무", fontSize = 10.sp, color = Color.Gray)
            } else {
                if (record.leave == Leave.HALF) Text("반차", fontSize = 10.sp, color = LeaveTeal, fontWeight = FontWeight.Bold, lineHeight = 12.sp)
                if (record.extraHours > 0) {
                    // 잔업별로 한 줄씩 (4개 이상이면 2개 + '외 n개')
                    val names = record.extras.map { it.short } +
                        listOfNotNull(if (record.customHours > 0) "추가" + formatHours(record.customHours) else null)
                    val shown = if (names.size > 3) names.take(2) + "외 ${names.size - 2}개" else names
                    shown.forEach { label ->
                        Text(
                            label,
                            fontSize = 10.sp,
                            color = OvertimeRed,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 11.sp,
                            maxLines = 1,
                        )
                    }
                    Text(
                        "+" + formatHours(record.extraHours),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = OvertimeRed,
                        lineHeight = 14.sp,
                    )
                }
            }
        }
    }
}

private fun Color.orIfUnspecified(other: Color): Color = if (this == Color.Unspecified) other else this

@Composable
fun MonthTotalCard(s: Summary) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            MiniStat("근무일", "${s.workDays}일")
            MiniStat("기본", formatHours(s.baseHours))
            MiniStat("추가", formatHours(s.extraHours))
            MiniStat("합계", formatHours(s.totalHours), highlight = true)
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, highlight: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.Gray)
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun DayEditDialog(
    date: LocalDate,
    existing: DayRecord?,
    onDismiss: () -> Unit,
    onSave: (DayRecord) -> Unit,
    onDelete: () -> Unit,
) {
    var baseWork by remember { mutableStateOf(existing?.baseWork ?: true) }
    var extras by remember { mutableStateOf(existing?.extras ?: emptyList()) }
    var memo by remember { mutableStateOf(existing?.memo ?: "") }
    var customHours by remember {
        mutableStateOf(existing?.customHours ?: 0.0)
    }
    var location by remember { mutableStateOf(existing?.location) }
    var locationText by remember { mutableStateOf(existing?.locationText ?: "") }
    var leave by remember { mutableStateOf(existing?.leave) }
    var saved by remember { mutableStateOf(existing != null) }
    var savedMsg by remember {
        mutableStateOf(if (existing != null) "저장된 기록이에요 · 버튼을 누르면 바로 바뀌어요" else "버튼을 누르면 바로 저장돼요")
    }
    val current = DayRecord(date, baseWork, extras, customHours = customHours, leave = leave)
    val total = current.totalHours
    val choices = ExtraWork.entries.filter { !it.custom && (!it.old || existing?.extras?.contains(it) == true) }
    val dow = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)

    // 버튼을 누를 때마다 바로 저장
    fun commit() {
        onSave(
            DayRecord(
                date, baseWork, extras.sortedBy { it.ordinal }, memo.trim(),
                customHours = customHours,
                location = location,
                locationText = if (location == WorkLocation.ETC) locationText.trim().take(40) else "",
                leave = leave,
            )
        )
        saved = true
        savedMsg = "저장됨 ✓"
    }

    AlertDialog(
        onDismissRequest = {
            if (saved && (memo.trim() != (existing?.memo ?: "") || locationText.trim() != (existing?.locationText ?: ""))) commit()
            onDismiss()
        },
        title = { Text("${date.monthValue}월 ${date.dayOfMonth}일 ($dow)") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("근무지역 (오늘 일한 곳을 먼저 고르세요)", fontWeight = FontWeight.Bold)
                WorkLocation.entries.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEach { loc ->
                            WorkButton(
                                title = if (loc == WorkLocation.ETC) "기타 (직접 입력)" else loc.label,
                                sub = null,
                                selected = location == loc,
                                color = LocationSlate,
                                modifier = Modifier.weight(1f),
                                small = true,
                            ) {
                                location = if (location == loc) null else loc
                                commit()
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (location == WorkLocation.ETC) {
                    OutlinedTextField(
                        value = locationText,
                        onValueChange = { locationText = it.take(40) },
                        label = { Text("기타 근무지역 직접 입력") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }

                Text("기본근무", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkButton("기본근무 8h", BASE_TIME_TEXT, baseWork, BaseBlue, Modifier.weight(1f)) {
                        baseWork = true
                        if (leave != null && leave != Leave.HALF) leave = null
                        commit()
                    }
                    WorkButton("기본근무 없음", "휴무·결근", !baseWork, Color.Gray, Modifier.weight(1f)) {
                        baseWork = false
                        if (leave == Leave.HALF) leave = null
                        commit()
                    }
                }

                Text("추가근무 (여러 개 선택 가능 · 다시 누르면 해제)", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                WorkButton("추가근무 없음", null, extras.isEmpty(), Color.Gray, Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    extras = emptyList(); commit()
                }
                WorkGroup.entries.forEach { g ->
                    val items = choices.filter { it.group() == g }
                    if (items.isNotEmpty()) {
                        Text(
                            "■ ${g.label}",
                            color = g.color,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                        items.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { type ->
                                    WorkButton(
                                        title = type.label,
                                        sub = if (type.custom) "직접 입력" else "+${formatHours(type.hours)}",
                                        selected = type in extras,
                                        color = g.color,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        extras = if (type in extras) extras - type else extras + type
                                        commit()
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (current.hasExtra) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFFFEBEE))
                            .padding(10.dp)
                    ) {
                        extras.sortedBy { it.ordinal }.forEach { t ->
                            Row(Modifier.fillMaxWidth()) {
                                Text(t.label, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Text("+${formatHours(t.hours)}", fontSize = 13.sp, color = OvertimeRed)
                            }
                        }
                        if (customHours > 0) {
                            Row(Modifier.fillMaxWidth()) {
                                Text("추가 잔업", fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Text("+${formatHours(customHours)}", fontSize = 13.sp, color = OvertimeRed)
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text("잔업 합계", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("+${formatHours(current.extraHours)}", fontWeight = FontWeight.Bold, color = OvertimeRed)
                        }
                    }
                }

                Text("휴가·휴무 (모두 유급휴무 · 반차는 기본 4h)", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WorkButton("휴가 없음", null, leave == null, Color.Gray, Modifier.weight(1f)) {
                        leave = null
                        if (!baseWork) baseWork = true
                        commit()
                    }
                    WorkButton("연차", "1일", leave == Leave.FULL, LeaveTeal, Modifier.weight(1f)) {
                        leave = Leave.FULL; baseWork = false; commit()
                    }
                    WorkButton("반차", "0.5일", leave == Leave.HALF, LeaveTeal, Modifier.weight(1f)) {
                        leave = Leave.HALF; baseWork = true; commit()
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Leave.SUMMER, Leave.WINTER, Leave.FAMILY).forEach { lv ->
                        WorkButton(lv.label, "1일", leave == lv, VacationBrown, Modifier.weight(1f)) {
                            leave = lv; baseWork = false; commit()
                        }
                    }
                }

                Text("추가 잔업 (위 항목과 함께 더할 수 있어요)", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (customHours > 0) WorkGroup.CUSTOM.color.copy(alpha = 0.14f) else Color.Transparent)
                        .border(2.dp, WorkGroup.CUSTOM.color.copy(alpha = if (customHours > 0) 1f else 0.4f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("추가 잔업", fontWeight = FontWeight.SemiBold, color = WorkGroup.CUSTOM.color, modifier = Modifier.weight(1f))
                    TextButton(onClick = { customHours = clampAddHours(customHours - 0.5); commit() }) {
                        Text("−", fontSize = 20.sp)
                    }
                    Text(formatHours(customHours), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    TextButton(onClick = { customHours = clampAddHours(customHours + 0.5); commit() }) {
                        Text("+", fontSize = 20.sp)
                    }
                }

                OutlinedTextField(
                    value = memo,
                    onValueChange = { memo = it },
                    label = { Text("메모 (선택)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "합계 ${formatHours(total)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(savedMsg, fontSize = 12.sp, color = TotalGreen, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            TextButton(onClick = { commit(); onDismiss() }) { Text("확인") }
        },
        dismissButton = {
            Row {
                if (saved) {
                    TextButton(onClick = onDelete) { Text("기록 삭제", color = SundayRed) }
                }
                TextButton(onClick = {
                    if (memo.trim() != (existing?.memo ?: "") || locationText.trim() != (existing?.locationText ?: "")) commit()
                    onDismiss()
                }) { Text("닫기") }
            }
        },
    )
}

/** 입력 화면의 큰 버튼. 고르면 색이 채워짐 */
@Composable
private fun WorkButton(
    title: String,
    sub: String?,
    selected: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .heightIn(min = if (small) 44.dp else 56.dp)
            .clip(shape)
            .background(if (selected) color else Color.White)
            .border(2.dp, if (selected) color else color.copy(alpha = 0.4f), shape)
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            title,
            fontWeight = FontWeight.Bold,
            fontSize = if (small) 12.sp else 15.sp,
            lineHeight = if (small) 14.sp else 18.sp,
            color = if (selected) Color.White else color,
            textAlign = TextAlign.Center,
        )
        if (sub != null) {
            Text(sub, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White else color.copy(alpha = 0.85f))
        }
    }
}
