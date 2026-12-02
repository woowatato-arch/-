package com.worktime.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.time.YearMonth
import java.util.Locale

/** 연간 근무기록: 연 합계, 월별 막대, 월별 표, 항목별 연간 합계 */
@Composable
fun YearScreen(vm: WorkViewModel, onOpenMonth: (YearMonth) -> Unit) {
    val year = vm.month.year
    val yearSummary = Summary.of(vm.recordsOfYear(year))
    val months = (1..12).map { m ->
        val ym = YearMonth.of(year, m)
        val list = vm.recordsOf(ym)
        val sm = Summary.of(list)
        val net: Long? = if (list.isEmpty()) null else {
            val pm = vm.payMonth(ym)
            val r = calcPay(list, vm.paySettings, pm)
            r.total - calcDeductions(r.total, ym, vm.paySettings, pm).sumOf { it.amount }
        }
        Triple(ym, sm, net)
    }
    val maxTotal = maxOf(1.0, months.maxOf { it.second.totalHours })
    val nf = NumberFormat.getNumberInstance(Locale.KOREA)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { vm.goToMonth(vm.month.minusYears(1)) }) { Text("◀", fontSize = 18.sp) }
            Text("${year}년", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { vm.goToMonth(vm.month.plusYears(1)) }) { Text("▶", fontSize = 18.sp) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            YearStat("근무일수", "${yearSummary.workDays}일", Color.Unspecified, Modifier.weight(1f))
            YearStat("기본근무", formatHours(yearSummary.baseHours), BaseBlue, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            YearStat("추가근무", formatHours(yearSummary.extraHours), OvertimeRed, Modifier.weight(1f))
            YearStat("총 근무시간", formatHours(yearSummary.totalHours), TotalGreen, Modifier.weight(1f))
        }

        // 월별 막대 (파랑 = 기본, 빨강 = 추가)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("월별 근무시간", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Row {
                    Text("■ 기본  ", color = BaseBlue, fontSize = 12.sp)
                    Text("■ 추가", color = OvertimeRed, fontSize = 12.sp)
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    months.forEach { (ym, sm, _) ->
                        Column(
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { onOpenMonth(ym) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom,
                        ) {
                            if (sm.totalHours > 0) {
                                Text("${sm.totalHours.toInt()}", fontSize = 9.sp, color = TotalGreen, maxLines = 1)
                            }
                            val frac = (sm.totalHours / maxTotal).toFloat()
                            Column(
                                Modifier
                                    .width(18.dp)
                                    .fillMaxHeight(frac.coerceIn(0.01f, 0.85f))
                                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                            ) {
                                if (sm.totalHours > 0) {
                                    Box(Modifier.fillMaxWidth().weight(maxOf(0.001f, (sm.extraHours / sm.totalHours).toFloat())).background(OvertimeRed))
                                    Box(Modifier.fillMaxWidth().weight(maxOf(0.001f, (sm.baseHours / sm.totalHours).toFloat())).background(BaseBlue))
                                } else {
                                    Box(Modifier.fillMaxSize().background(Color(0xFFE0E0E0)))
                                }
                            }
                            Text("${ym.monthValue}", fontSize = 10.sp, color = Color.Gray)
                        }
                    }
                }
            }
        }

        // 월별 표
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                Text("월별 근무기록", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("월을 누르면 그 달 달력으로 이동해요.", fontSize = 12.sp, color = Color.Gray)
                YearRow("월", "근무일", "기본", "추가", "합계", "실수령(원)", header = true)
                HorizontalDivider()
                months.forEach { (ym, sm, net) ->
                    val has = sm.workDays > 0 || net != null
                    YearRow(
                        "${ym.monthValue}월",
                        if (has) "${sm.workDays}일" else "-",
                        if (has) formatHours(sm.baseHours) else "-",
                        if (has) formatHours(sm.extraHours) else "-",
                        if (has) formatHours(sm.totalHours) else "-",
                        net?.let { nf.format(it) } ?: "-",
                        onClick = { onOpenMonth(ym) },
                    )
                }
                HorizontalDivider()
                YearRow(
                    "합계", "${yearSummary.workDays}일", formatHours(yearSummary.baseHours),
                    formatHours(yearSummary.extraHours), formatHours(yearSummary.totalHours),
                    months.mapNotNull { it.third }.sum().takeIf { it > 0 }?.let { nf.format(it) } ?: "-",
                    header = true,
                )
            }
        }

        // 연간 유급휴무일
        Text("연간 유급휴무일", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        PaidOffTable(PaidOff.of(vm.recordsOfYear(year), java.time.LocalDate.of(year, 1, 1), java.time.LocalDate.of(year, 12, 31)))

        // 근무지역별 연간
        Text("근무지역별 연간 근무", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        LocationTable(vm.recordsOfYear(year))

        // 항목별 연간 합계
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("항목별 연간 추가근무", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                yearSummary.shownTypes.forEach { t ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Text(t.label, modifier = Modifier.weight(2f))
                        Text("${yearSummary.extraCounts[t] ?: 0}회", modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                        Text(formatHours(yearSummary.extraHoursBy[t] ?: 0.0), modifier = Modifier.weight(1f), textAlign = TextAlign.End)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun YearStat(label: String, value: String, color: Color, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp)) {
            Text(label, color = Color.Gray, fontSize = 13.sp)
            Text(
                value,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurface else color,
            )
        }
    }
}

@Composable
private fun YearRow(
    m: String, days: String, base: String, extra: String, total: String, net: String,
    header: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val w = if (header) FontWeight.Bold else FontWeight.Normal
    val fs = 12.sp
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(m, Modifier.weight(0.8f), fontWeight = w, fontSize = fs)
        Text(days, Modifier.weight(0.9f), fontWeight = w, fontSize = fs, textAlign = TextAlign.End)
        Text(base, Modifier.weight(1f), fontWeight = w, fontSize = fs, textAlign = TextAlign.End, color = if (header) Color.Unspecified else BaseBlue)
        Text(extra, Modifier.weight(1f), fontWeight = w, fontSize = fs, textAlign = TextAlign.End, color = if (header) Color.Unspecified else OvertimeRed)
        Text(total, Modifier.weight(1.1f), fontWeight = FontWeight.Bold, fontSize = fs, textAlign = TextAlign.End, color = if (header) Color.Unspecified else TotalGreen)
        Text(net, Modifier.weight(1.6f), fontWeight = w, fontSize = fs, textAlign = TextAlign.End)
    }
}
