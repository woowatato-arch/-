package com.worktime.app

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToLong

/** 급여 설정 (한 번 입력하면 매달 사용) */
data class PaySettings(
    val basePay: Long = 0,
    val rate: Long = 12003,
    val fullAttendance: Long = 0,
    /** 기타장려수당을 받는지: null = 아직 안 물어봄 */
    val otherOn: Boolean? = null,
    val otherDefault: Long = 0,
    /** 연장근무수당에서 뺄 항목 */
    val excluded: Set<ExtraWork> = emptySet(),
    /** 공제대상 가족 수 (본인 포함) */
    val family: Int = 1,
    /** 8~20세 자녀 수 */
    val kids: Int = 0,
    /** 비과세 금액 (월) */
    val nonTaxable: Long = 0,
    /** 보험료 기준 보수월액 (0 = 이번 달 과세 급여) */
    val insuranceBase: Long = 0,
    val unionFee: Long = 15000,
)

/** 달별 입력 */
data class PayMonth(val full: Boolean = true, val other: Long? = null, val tax: Long? = null)

class PayRepository(context: Context) {
    private val p = context.getSharedPreferences("pay", Context.MODE_PRIVATE)

    fun loadSettings() = PaySettings(
        basePay = p.getLong("base", 0),
        rate = p.getLong("rate", 12003),
        fullAttendance = p.getLong("full", 0),
        otherOn = when (p.getInt("otherOn", -1)) { 1 -> true; 0 -> false; else -> null },
        otherDefault = p.getLong("other", 0),
        excluded = (p.getStringSet("excluded", emptySet()) ?: emptySet())
            .mapNotNull { runCatching { ExtraWork.valueOf(it) }.getOrNull() }.toSet(),
        family = p.getInt("family", 1),
        kids = p.getInt("kids", 0),
        nonTaxable = p.getLong("nontax", 0),
        insuranceBase = p.getLong("insBase", 0),
        unionFee = p.getLong("union", 15000),
    )

    fun saveSettings(s: PaySettings) {
        p.edit()
            .putLong("base", s.basePay).putLong("rate", s.rate).putLong("full", s.fullAttendance)
            .putInt("otherOn", when (s.otherOn) { true -> 1; false -> 0; null -> -1 })
            .putLong("other", s.otherDefault)
            .putStringSet("excluded", s.excluded.map { it.name }.toSet())
            .putInt("family", s.family).putInt("kids", s.kids)
            .putLong("nontax", s.nonTaxable).putLong("insBase", s.insuranceBase).putLong("union", s.unionFee)
            .apply()
    }

    fun loadMonth(ym: YearMonth) = PayMonth(
        full = p.getBoolean("full_$ym", true),
        other = if (p.contains("other_$ym")) p.getLong("other_$ym", 0) else null,
        tax = if (p.contains("tax_$ym")) p.getLong("tax_$ym", 0) else null,
    )

    /** 급여 설정을 한 번이라도 저장했는지 */
    fun hasSettings(): Boolean = listOf("base", "rate", "full", "family", "union", "otherOn").any { p.contains(it) }

    /** 저장된 모든 달별 입력 */
    fun allMonths(): Map<YearMonth, PayMonth> {
        val re = Regex("^(full|other|tax)_(\\d{4}-\\d{2})$")
        return p.all.keys.mapNotNull { re.find(it)?.groupValues?.get(2) }.toSet()
            .mapNotNull { runCatching { YearMonth.parse(it) }.getOrNull() }
            .associateWith { loadMonth(it) }
    }

    fun saveMonth(ym: YearMonth, m: PayMonth) {
        val e = p.edit().putBoolean("full_$ym", m.full)
        if (m.other == null) e.remove("other_$ym") else e.putLong("other_$ym", m.other)
        if (m.tax == null) e.remove("tax_$ym") else e.putLong("tax_$ym", m.tax)
        e.apply()
    }
}

/** 공제 항목 하나 */
data class Deduction(val name: String, val amount: Long, val note: String)

private fun floor10(x: Double): Long = if (x <= 0) 0 else (kotlin.math.floor(x / 10) * 10).toLong()

private fun pensionRate(year: Int): Double =
    if (year <= 2025) 0.045 else minOf(0.065, 0.0475 + 0.0025 * (year - 2026))

/** 국민연금 기준소득월액 하한·상한 (2026.7~2027.6: 41만~659만) */
private fun pensionLimits(ym: YearMonth): Pair<Double, Double> =
    if (ym >= YearMonth.of(2026, 7)) 410_000.0 to 6_590_000.0 else 400_000.0 to 6_370_000.0

/** 근로소득 간이세액표(소득세법 시행령 별표2) 계산식으로 낸 월 소득세 추정치 */
fun incomeTaxEstimate(monthly: Double, family: Int): Double {
    if (monthly <= 0) return 0.0
    val g = monthly * 12
    var e = when {
        g <= 5e6 -> g * 0.7
        g <= 15e6 -> 3.5e6 + (g - 5e6) * 0.4
        g <= 45e6 -> 7.5e6 + (g - 15e6) * 0.15
        g <= 100e6 -> 12e6 + (g - 45e6) * 0.05
        else -> 14.75e6 + (g - 100e6) * 0.02
    }
    e = minOf(e, 2e7)
    val basic = 1.5e6 * family
    val pens = minOf(monthly, 6.37e6) * 0.045 * 12
    val (a, b) = when (family) {
        1 -> 3.1e6 to doubleArrayOf(0.04, 0.015, 0.005)
        2 -> 3.6e6 to doubleArrayOf(0.04, 0.02, 0.01)
        else -> 5e6 to doubleArrayOf(0.07, 0.05, 0.03)
    }
    var sp = when {
        g <= 30e6 -> a + g * b[0]
        g <= 45e6 -> a + g * b[0] - (g - 30e6) * 0.05
        g <= 70e6 -> a + g * b[1]
        else -> a + g * b[2]
    }
    if (family >= 3) sp += maxOf(0.0, g - 40e6) * 0.04
    val t = maxOf(0.0, g - e - basic - pens - sp)
    val brackets = listOf(
        Triple(14e6, 0.06, 0.0), Triple(50e6, 0.15, 1.26e6), Triple(88e6, 0.24, 5.76e6),
        Triple(150e6, 0.35, 15.44e6), Triple(300e6, 0.38, 19.94e6), Triple(500e6, 0.40, 25.94e6),
        Triple(1e9, 0.42, 35.94e6), Triple(Double.MAX_VALUE, 0.45, 65.94e6),
    )
    val tax = brackets.first { t <= it.first }.let { t * it.second - it.third }
    var credit = if (tax <= 1.3e6) tax * 0.55 else 715_000 + (tax - 1.3e6) * 0.3
    val limit = when {
        g <= 33e6 -> 740_000.0
        g <= 70e6 -> maxOf(660_000.0, 740_000 - (g - 33e6) * 0.008)
        g <= 120e6 -> maxOf(500_000.0, 660_000 - (g - 70e6) * 0.5)
        else -> maxOf(200_000.0, 500_000 - (g - 120e6) * 0.5)
    }
    credit = minOf(credit, limit)
    return maxOf(0.0, (tax - credit) / 12)
}

fun calcDeductions(gross: Long, ym: YearMonth, s: PaySettings, m: PayMonth): List<Deduction> {
    if (gross <= 0) return emptyList()
    val taxable = maxOf(0L, gross - s.nonTaxable).toDouble()
    val insBase = if (s.insuranceBase > 0) s.insuranceBase.toDouble() else taxable
    val (lo, hi) = pensionLimits(ym)
    val pension = floor10(insBase.coerceIn(lo, hi) * pensionRate(ym.year))
    val health = floor10(insBase * 0.03595)
    val care = floor10(health * 0.9448 / 7.19)
    val employment = floor10(insBase * 0.009)
    val incomeTax = m.tax ?: run {
        val childCredit = when (s.kids) { 0 -> 0; 1 -> 20_830; else -> 45_830 + (s.kids - 2) * 33_330 }
        floor10(incomeTaxEstimate(taxable, s.family) - childCredit)
    }
    val local = floor10(incomeTax * 0.1)
    return listOf(
        Deduction("소득세", incomeTax, if (m.tax != null) "직접 입력" else "간이세액표 계산식 추정"),
        Deduction("주민세 (지방소득세)", local, "소득세의 10%"),
        Deduction("국민연금", pension, "4.75%"),
        Deduction("건강보험", health, "3.595%"),
        Deduction("장기요양", care, "건강보험료의 13.14%"),
        Deduction("고용보험", employment, "0.9%"),
        Deduction("조합비", s.unionFee, "고정"),
    )
}

data class PayResult(
    val overtimeHours: Double,
    val nightHours: Double,
    val overtimePay: Long,
    val nightPay: Long,
    val fullPay: Long,
    val otherPay: Long,
    val basePay: Long,
) {
    val total: Long get() = basePay + overtimePay + nightPay + fullPay + otherPay
}

fun calcPay(records: List<DayRecord>, s: PaySettings, m: PayMonth): PayResult {
    val otH = records.sumOf { r -> r.extras.filter { it !in s.excluded && !it.custom }.sumOf { it.hours } } +
        (if (ExtraWork.EXTRA_OT in s.excluded) 0.0 else records.sumOf { it.customHours })
    // 야간수당 시간: 야간근무(10.5h)는 7h로, 야간근무(4h)는 4h로 계산
    val nightH = records.sumOf { r ->
        r.extras.sumOf { when (it) { ExtraWork.NIGHT -> 7.0; ExtraWork.NIGHT_4 -> it.hours; else -> 0.0 } }
    }
    return PayResult(
        overtimeHours = otH,
        nightHours = nightH,
        overtimePay = (otH * s.rate * 1.5).roundToLong(),
        nightPay = (nightH * 0.5 * s.rate).roundToLong(),
        fullPay = if (m.full) s.fullAttendance else 0,
        otherPay = m.other ?: 0,
        basePay = s.basePay,
    )
}

fun won(v: Long): String = NumberFormat.getNumberInstance(Locale.KOREA).format(v) + "원"

private fun parseWon(text: String): Long =
    text.filter { it.isDigit() }.take(10).toLongOrNull() ?: 0

@Composable
fun PayScreen(vm: WorkViewModel) {
    val month = vm.month
    val s = vm.paySettings
    val m = vm.payMonth(month)
    val r = calcPay(vm.recordsOf(month), s, m)
    val rateText = NumberFormat.getNumberInstance(Locale.KOREA).format(s.rate)

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MonthHeader(month, vm::prevMonth, vm::nextMonth, vm::thisMonth)

        val deductions = calcDeductions(r.total, month, s, m)
        val dedTotal = deductions.sumOf { it.amount }
        val net = r.total - dedTotal

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Text("${month.year}년 ${month.monthValue}월 예상 실수령액", color = Color.Gray)
                Text(won(net), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = TotalGreen)
                Text("지급 ${won(r.total)} − 공제 ${won(dedTotal)} (예상)", fontSize = 13.sp, color = Color.Gray)
            }
        }

        // 급여 명세: 수입과 공제를 한 화면에
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text("${month.monthValue}월 급여 명세 (예상)", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(Modifier.height(8.dp))
                Text("수입 (지급)", fontWeight = FontWeight.Bold, color = BaseBlue)
                PayRow("기본급", if (r.basePay > 0) "고정급" else "아래 칸에 입력하세요", r.basePay)
                PayRow("연장근무수당", "${formatHours(r.overtimeHours)} × ${rateText}원 × 1.5", r.overtimePay)
                PayRow("야간근로수당", "${formatHours(r.nightHours)} × 0.5 × ${rateText}원", r.nightPay)
                PayRow("만근수당", if (m.full) "만근" else "이번 달 만근 아님", r.fullPay)
                PayRow("기타장려수당", if ((m.other ?: 0) > 0) "이번 달 입력 금액" else "이번 달 입력 없음", r.otherPay)
                SumRow("지급 합계", r.total, BaseBlue)

                Spacer(Modifier.height(12.dp))
                Text("공제", fontWeight = FontWeight.Bold, color = OvertimeRed)
                deductions.forEach { PayRow(it.name, it.note, it.amount) }
                SumRow("공제 합계", dedTotal, OvertimeRed)

                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("실수령액", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Text(won(net), fontWeight = FontWeight.Bold, fontSize = 22.sp, color = TotalGreen)
                }
                Text(
                    "4대보험은 2026년 요율로 계산해요. 소득세는 간이세액표 계산식으로 낸 추정치라 실제 명세서와 1~2만 원 정도 다를 수 있어요. 정확한 소득세를 알면 '이번 달 입력'에 직접 넣으세요.",
                    fontSize = 12.sp, color = Color.Gray,
                )
            }
        }

        // 기본급 (고정급) 입력
        Card(
            Modifier.fillMaxWidth(),
            border = androidx.compose.foundation.BorderStroke(2.dp, BaseBlue),
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("기본급 (고정급)", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = BaseBlue)
                Text("매달 받는 고정 금액이에요. 한 번 입력하면 매달 그대로 계산돼요.", fontSize = 13.sp, color = Color.Gray)
                Spacer(Modifier.height(8.dp))
                WonField("기본급 (월)", s.basePay, "base") { vm.savePaySettings(s.copy(basePay = parseWon(it))) }
            }
        }

        // 이번 달 입력
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("${month.monthValue}월 입력", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.savePayMonth(month, m.copy(full = !m.full)) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = m.full, onCheckedChange = { vm.savePayMonth(month, m.copy(full = it)) })
                    Text("이번 달 만근했어요")
                }
                MangeunCheck(month, vm.recordsOf(month))
                WonField(
                    label = "이번 달 기타장려수당 (없으면 비워두세요)",
                    value = m.other,
                    key = "mOther$month",
                ) { text -> vm.savePayMonth(month, m.copy(other = if (text.isBlank()) null else parseWon(text))) }
                Spacer(Modifier.height(8.dp))
                WonField(
                    label = "소득세 직접 입력 (비우면 자동 계산)",
                    value = m.tax,
                    key = "mTax$month",
                ) { text -> vm.savePayMonth(month, m.copy(tax = if (text.isBlank()) null else parseWon(text))) }
            }
        }

        // 급여 설정
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("급여 설정", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("한 번 입력하면 매달 그대로 쓰여요.", color = Color.Gray, fontSize = 13.sp)

                WonField("시간당 단가", s.rate, "rate") { vm.savePaySettings(s.copy(rate = parseWon(it))) }
                Text("연장근무수당 = 연장시간 × 단가 × 1.5, 야간근로수당 = 야간시간 × 0.5 × 단가", fontSize = 12.sp, color = Color.Gray)
                WonField("만근수당 (월, 만근한 달에만)", s.fullAttendance, "full") { vm.savePaySettings(s.copy(fullAttendance = parseWon(it))) }

                HorizontalDivider()
                Text("세금·보험 계산 설정", fontWeight = FontWeight.SemiBold)
                WonField("공제대상 가족 수 (본인 포함)", s.family.toLong(), "family", suffix = "명") {
                    vm.savePaySettings(s.copy(family = parseWon(it).toInt().coerceIn(1, 20)))
                }
                WonField("8~20세 자녀 수", s.kids.toLong(), "kids", suffix = "명") {
                    vm.savePaySettings(s.copy(kids = parseWon(it).toInt().coerceIn(0, 10)))
                }
                WonField("비과세 금액 (월, 식대 등)", s.nonTaxable, "nontax") { vm.savePaySettings(s.copy(nonTaxable = parseWon(it))) }
                WonField("보험료 기준 보수월액 (비우면 이번 달 급여)", s.insuranceBase, "insBase") { vm.savePaySettings(s.copy(insuranceBase = parseWon(it))) }
                WonField("조합비 (월)", s.unionFee, "union") { vm.savePaySettings(s.copy(unionFee = parseWon(it))) }

                HorizontalDivider()
                Text("연장근무수당에 넣을 항목", fontWeight = FontWeight.SemiBold)
                ExtraWork.entries.filter { !it.old }.forEach { t ->
                    val on = t !in s.excluded
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                vm.savePaySettings(s.copy(excluded = if (on) s.excluded + t else s.excluded - t))
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = on, onCheckedChange = null)
                        Text(t.label, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SumRow(title: String, amount: Long, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(won(amount), fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun PayRow(title: String, sub: String, amount: Long) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title)
            Text(sub, fontSize = 12.sp, color = Color.Gray)
        }
        Text(won(amount), fontWeight = FontWeight.SemiBold)
    }
    HorizontalDivider(color = Color(0xFFEEEEEE))
}

/** 숫자(원) 입력칸. key가 바뀌면 입력 내용을 새 값으로 다시 채움 */
@Composable
private fun WonField(label: String, value: Long?, key: String, suffix: String = "원", onChange: (String) -> Unit) {
    var text by remember(key) { mutableStateOf(value?.takeIf { it > 0 }?.toString() ?: "") }
    OutlinedTextField(
        value = text,
        onValueChange = { new ->
            text = new.filter { it.isDigit() }.take(10)
            onChange(text)
        },
        label = { Text(label) },
        suffix = { Text(suffix) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
        textStyle = MaterialTheme.typography.bodyLarge,
    )
}

/** 만근 자동 판정 안내: 소정근로일(평일, 공휴일 제외)을 근무 또는 유급휴가로 채웠는지 */
@Composable
private fun MangeunCheck(month: YearMonth, records: List<DayRecord>) {
    val byDate = records.associateBy { it.date }
    val today = java.time.LocalDate.now()
    var need = 0; var work = 0; var paid = 0; var miss = 0
    for (d in 1..month.lengthOfMonth()) {
        val date = month.atDay(d)
        if (!Holidays.isWeekday(date) || Holidays.of(date) != null) continue
        need++
        val r = byDate[date]
        when {
            r?.leave != null -> paid++
            r != null && r.totalHours > 0 -> work++
            !date.isAfter(today) -> miss++
        }
    }
    val left = need - work - paid - miss
    val (msg, color) = when {
        miss > 0 -> "만근 미달일 수 있어요 (빈 날 ${miss}일을 확인하세요)" to SundayRed
        left > 0 -> "지금까지는 만근 진행 중이에요 (남은 날 ${left}일)" to TotalGreen
        else -> "만근 조건을 채웠어요" to TotalGreen
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(Color(0xFFDCE7F7), RoundedCornerShape(10.dp))
            .padding(10.dp),
    ) {
        Text("소정근로일(평일, 공휴일 제외) ${need}일 중 근무 ${work}일 · 유급휴가 ${paid}일", fontSize = 13.sp)
        Text(msg, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
    }
}
