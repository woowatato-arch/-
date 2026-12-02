package com.worktime.app

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

/** 한 해의 연차: 기초 연차 개수와 월별 계획 */
data class LeaveYear(val base: Double = 0.0, val plan: Map<Int, Double> = emptyMap())

/** 0 ~ 400일, 0.5일 단위 */
fun clampLeave(v: Double): Double = (Math.round(v * 2) / 2.0).coerceIn(0.0, 400.0)

fun formatDays(d: Double): String = hoursNumber(d) + "일"

/** 연차 설정 저장 (웹앱 백업과 같은 JSON 형식) */
class LeaveRepository(context: Context) {
    private val p = context.getSharedPreferences("leave", Context.MODE_PRIVATE)

    fun load(): Map<Int, LeaveYear> = runCatching {
        val y = JSONObject(p.getString("data", null) ?: return emptyMap()).getJSONObject("y")
        y.keys().asSequence().mapNotNull { key ->
            val year = key.toIntOrNull() ?: return@mapNotNull null
            val o = y.getJSONObject(key)
            val planObj = o.optJSONObject("plan")
            val plan = planObj?.keys()?.asSequence()?.mapNotNull { m ->
                val mm = m.toIntOrNull()?.takeIf { it in 1..12 } ?: return@mapNotNull null
                mm to clampLeave(planObj.optDouble(m, 0.0))
            }?.filter { it.second > 0 }?.toMap() ?: emptyMap()
            year to LeaveYear(clampLeave(o.optDouble("base", 0.0)), plan)
        }.toMap()
    }.getOrDefault(emptyMap())

    fun save(data: Map<Int, LeaveYear>) {
        val y = JSONObject()
        data.forEach { (year, ly) ->
            val plan = JSONObject()
            ly.plan.forEach { (m, v) -> plan.put(m.toString(), v) }
            y.put(year.toString(), JSONObject().put("base", ly.base).put("plan", plan))
        }
        p.edit().putString("data", JSONObject().put("y", y).toString()).apply()
    }
}

private fun parseDays(text: String): Double =
    clampLeave(text.filter { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0)

@Composable
fun LeaveScreen(vm: WorkViewModel, onOpenDay: (DayRecord) -> Unit) {
    val year = vm.month.year
    val ly = vm.leaveYear(year)
    val records = vm.recordsOfYear(year).filter { it.leave != null }
    val usedByMonth = (1..12).map { m -> records.filter { it.date.monthValue == m }.sumOf { it.leaveDays } }
    val used = usedByMonth.sum()
    val planTotal = ly.plan.values.sum()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { vm.goToMonth(vm.month.minusYears(1)) }) { Text("◀", fontSize = 18.sp) }
            Text("${year}년 연차", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = { vm.goToMonth(vm.month.plusYears(1)) }) { Text("▶", fontSize = 18.sp) }
        }

        // 기초 연차 입력
        Card(Modifier.fillMaxWidth(), border = BorderStroke(2.dp, LeaveTeal)) {
            Column(Modifier.padding(14.dp)) {
                Text("기초 연차", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = LeaveTeal)
                Text("올해 받은 연차 개수를 입력하세요. 0.5일 단위로 넣을 수 있어요.", fontSize = 13.sp, color = Color.Gray)
                DaysField(ly.base, "base$year", Modifier.padding(top = 8.dp).width(140.dp), big = true) {
                    vm.saveLeaveYear(year, ly.copy(base = it))
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LeaveStat("사용", formatDays(used), LeaveTeal, Modifier.weight(1f))
            LeaveStat("잔여", formatDays(ly.base - used), if (ly.base - used < 0) SundayRed else TotalGreen, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LeaveStat("계획 합계", formatDays(planTotal), Color.Unspecified, Modifier.weight(1f))
            LeaveStat("계획 대비 남은 연차", formatDays(ly.base - planTotal), Color.Unspecified, Modifier.weight(1f))
        }

        // 월별 계획과 사용실적
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("월별 연차 계획과 사용실적", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("계획은 직접 입력하고, 사용은 달력에 연차·반차로 입력한 날로 자동 계산돼요.", fontSize = 12.sp, color = Color.Gray)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
                    Text("월", Modifier.weight(0.7f), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("계획", Modifier.weight(1.3f), fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = TextAlign.Center)
                    Text("사용", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = TextAlign.End)
                    Text("누적", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = TextAlign.End)
                    Text("잔여", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 13.sp, textAlign = TextAlign.End)
                }
                HorizontalDivider()
                var cum = 0.0
                (1..12).forEach { m ->
                    val u = usedByMonth[m - 1]
                    cum += u
                    val left = ly.base - cum
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${m}월", Modifier.weight(0.7f), fontSize = 14.sp)
                        DaysField(ly.plan[m] ?: 0.0, "plan$year-$m", Modifier.weight(1.3f).padding(horizontal = 4.dp)) { v ->
                            val newPlan = if (v > 0) ly.plan + (m to v) else ly.plan - m
                            vm.saveLeaveYear(year, ly.copy(plan = newPlan))
                        }
                        Text(if (u > 0) formatDays(u) else "-", Modifier.weight(1f), fontSize = 14.sp, textAlign = TextAlign.End, color = LeaveTeal)
                        Text(if (cum > 0) formatDays(cum) else "-", Modifier.weight(1f), fontSize = 14.sp, textAlign = TextAlign.End)
                        Text(formatDays(left), Modifier.weight(1f), fontSize = 14.sp, textAlign = TextAlign.End, color = if (left < 0) SundayRed else Color.Unspecified)
                    }
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text("합계", Modifier.weight(0.7f), fontWeight = FontWeight.Bold)
                    Text(formatDays(planTotal), Modifier.weight(1.3f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text(formatDays(used), Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                    Spacer(Modifier.weight(1f))
                    Text(formatDays(ly.base - used), Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                }
            }
        }

        // 사용 날짜
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("휴가 사용 현황", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("여름·겨울·경조휴가는 연차에서 빠지지 않아요.", fontSize = 12.sp, color = Color.Gray)
                Leave.entries.forEach { l ->
                    val n = records.filter { it.leave == l }.sumOf { it.paidLeaveDays }
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(l.label, Modifier.weight(1f))
                        Text(if (n > 0) formatDays(n) else "-")
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text("휴가 사용 날짜", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                if (records.isEmpty()) {
                    Text(
                        "아직 사용한 휴가가 없어요. 달력에서 날짜를 눌러 연차·반차·휴가를 고르면 여기 나와요.",
                        color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
                    )
                }
                records.forEach { r ->
                    val dow = r.date.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.KOREAN)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDay(r) }
                            .padding(vertical = 8.dp),
                    ) {
                        Text("${r.date.monthValue}월 ${r.date.dayOfMonth}일 ($dow)", Modifier.weight(1f))
                        Text(
                            r.leave?.label ?: "",
                            color = if (r.leave?.annual == true) LeaveTeal else VacationBrown,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(72.dp),
                        )
                        Text(formatDays(r.paidLeaveDays), textAlign = TextAlign.End)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun LeaveStat(label: String, value: String, color: Color, modifier: Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(14.dp)) {
            Text(label, color = Color.Gray, fontSize = 13.sp)
            Text(value, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }
}

/** 일수 입력칸 (0.5 단위). key가 바뀌면 새 값으로 다시 채움 */
@Composable
private fun DaysField(value: Double, key: String, modifier: Modifier, big: Boolean = false, onChange: (Double) -> Unit) {
    var text by remember(key) { mutableStateOf(if (value > 0) hoursNumber(value) else "") }
    OutlinedTextField(
        value = text,
        onValueChange = { new ->
            text = new.filter { it.isDigit() || it == '.' }.take(5)
            onChange(parseDays(text))
        },
        placeholder = { Text("0") },
        suffix = { if (big) Text("일") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = TextStyle(
            fontSize = if (big) 20.sp else 14.sp,
            fontWeight = if (big) FontWeight.Bold else FontWeight.Normal,
            textAlign = TextAlign.Center,
        ),
        modifier = modifier,
    )
}
