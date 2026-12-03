package com.worktime.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun StatsScreen(vm: WorkViewModel) {
    val month = vm.month
    val monthRecords = vm.recordsOf(month)
    val s = Summary.of(monthRecords)
    val y = Summary.of(vm.recordsOfYear(month.year))

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
    ) {
        MonthHeader(month, vm::prevMonth, vm::nextMonth, vm::thisMonth)

        // 월 요약
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("근무일수", "${s.workDays}일", Modifier.weight(1f))
            StatCard("기본근무", formatHours(s.baseHours), Modifier.weight(1f), sub = "${s.baseDays}일 × 8h", valueColor = BaseBlue)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatCard("추가근무", formatHours(s.extraHours), Modifier.weight(1f), valueColor = OvertimeRed)
            StatCard("총 근무시간", formatHours(s.totalHours), Modifier.weight(1f), highlight = true)
        }

        // 항목별 통계
        SectionTitle("항목별 추가근무 (${month.monthValue}월)")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                TableRow("항목", "횟수", "시간", header = true)
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                s.shownTypes.forEach { t ->
                    val n = s.extraCounts[t] ?: 0
                    TableRow(t.label, "${n}회", formatHours(s.extraHoursBy[t] ?: 0.0), color = t.color())
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                TableRow(
                    "합계",
                    "${s.extraCounts.values.sum()}회",
                    formatHours(s.extraHours),
                    header = true,
                )
            }
        }

        // 유급휴무일
        SectionTitle("유급휴무일 (${month.monthValue}월)")
        PaidOffTable(PaidOff.of(monthRecords, month.atDay(1), month.atEndOfMonth()))

        // 근무지역별
        SectionTitle("근무지역별 (${month.monthValue}월)")
        LocationTable(monthRecords)

        // 연간 누계
        SectionTitle("${month.year}년 누계")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                TableRow("근무일수", "", "${y.workDays}일")
                TableRow("기본근무", "", formatHours(y.baseHours))
                TableRow("추가근무", "", formatHours(y.extraHours))
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                TableRow("총 근무시간", "", formatHours(y.totalHours), header = true)
            }
        }

        // 일별 내역
        SectionTitle("일별 내역")
        if (monthRecords.isEmpty()) {
            Text(
                "이 달에 입력된 기록이 없어요.",
                color = Color.Gray,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    monthRecords.forEachIndexed { i, r ->
                        if (i > 0) HorizontalDivider(color = Color(0xFFEEEEEE))
                        DailyRow(r)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    modifier: Modifier,
    sub: String? = null,
    highlight: Boolean = false,
    valueColor: Color = Color.Unspecified,
) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        val fg = when {
            highlight -> Color.White
            valueColor != Color.Unspecified -> valueColor
            else -> MaterialTheme.colorScheme.onSurface
        }
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = if (highlight) Color.White else Color.Gray)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = fg)
            if (sub != null) {
                Text(sub, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            }
        }
    }
}

@Composable
private fun TableRow(
    a: String,
    b: String,
    c: String,
    header: Boolean = false,
    color: Color = Color.Unspecified,
) {
    val weight = if (header) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(a, Modifier.weight(2f), fontWeight = weight, color = color)
        Text(b, Modifier.weight(1f), fontWeight = weight, textAlign = TextAlign.End)
        Text(c, Modifier.weight(1f), fontWeight = weight, textAlign = TextAlign.End)
    }
}

@Composable
private fun DailyRow(r: DayRecord) {
    val dow = r.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${r.date.dayOfMonth}일($dow)",
            modifier = Modifier.width(72.dp),
            color = dayColor(r.date).let { if (it == Color.Unspecified) MaterialTheme.colorScheme.onSurface else it },
        )
        Column(Modifier.weight(1f)) {
            val parts = buildList {
                Holidays.of(r.date)?.let { add(it.second) }
                if (r.locationName.isNotBlank()) add(r.locationName)
                r.leave?.let { add(it.label) }
                if (r.baseWork) add("기본 ${formatHours(r.baseHours)}")
                r.extras.forEach { add("${it.label} +${formatHours(it.hours)}") }
                if (r.customHours > 0) add("추가 잔업 +${formatHours(r.customHours)}")
                if (r.extras.size + (if (r.customHours > 0) 1 else 0) > 1) add("잔업 합계 +${formatHours(r.extraHours)}")
                if (!r.baseWork && !r.hasExtra && r.leave == null) add("휴무")
            }
            Text(parts.joinToString(" · "))
            if (r.memo.isNotBlank()) {
                Text(r.memo, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            }
        }
        Text(formatHours(r.totalHours), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    }
}

/** 근무지역별 일수·근무시간 표 (월별·연간 공용) */
@Composable
fun LocationTable(records: List<DayRecord>) {
    val stats = locationStats(records)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            if (stats.isEmpty()) {
                Text("근무지역을 입력한 기록이 없어요.", color = Color.Gray)
            } else {
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("근무지역", Modifier.weight(2f), fontWeight = FontWeight.Bold)
                    Text("일수", Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                    Text("근무시간", Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                stats.forEach { (name, days, hours) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(name, Modifier.weight(2f))
                        Text("${days}일", Modifier.weight(1f), textAlign = TextAlign.End)
                        Text(formatHours(hours), Modifier.weight(1f), textAlign = TextAlign.End)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("합계", Modifier.weight(2f), fontWeight = FontWeight.Bold)
                    Text("${stats.sumOf { it.second }}일", Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                    Text(formatHours(stats.sumOf { it.third }), Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                }
            }
        }
    }
}

/** 유급휴무일 표: 평일 공휴일 + 휴가 종류별 (월별·연간 공용) */
@Composable
fun PaidOffTable(p: PaidOff) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            val rows = listOf("평일 공휴일" to p.holidays.toDouble()) + Leave.entries.map { it.label to (p.byLeave[it] ?: 0.0) }
            rows.forEach { (name, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(name, Modifier.weight(1f))
                    Text(if (v > 0) hoursNumber(v) + "일" else "-", textAlign = TextAlign.End)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text("유급휴무 합계", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text(hoursNumber(p.total) + "일", fontWeight = FontWeight.Bold)
            }
            if (p.holidayWorked > 0) {
                Text("공휴일에 근무한 날 ${p.holidayWorked}일은 유급휴무에서 빼고 근무일로 셌어요.", fontSize = 12.sp, color = Color.Gray)
            }
        }
    }
}
