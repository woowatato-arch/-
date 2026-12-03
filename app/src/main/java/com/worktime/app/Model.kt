package com.worktime.app

import java.time.LocalDate
import java.util.Locale

/** 기본근무: 하루 8시간 (08:30 ~ 17:30) */
const val BASE_HOURS = 8.0
const val BASE_TIME_TEXT = "08:30 ~ 17:30"

/**
 * 추가근무 항목 (하루에 여러 개 선택 가능)
 * custom = 시간을 그날그날 직접 입력하는 항목
 * old = 예전 항목. 선택 목록에는 안 나오고 이미 입력한 기록 표시용
 */
enum class ExtraWork(
    val label: String,
    val short: String,
    val hours: Double,
    val custom: Boolean = false,
    val old: Boolean = false,
) {
    LUNCH_SHIFT("점심교대근무", "점심", 0.5),
    EARLY("조출", "조출", 1.0),
    OVERTIME_1("잔업(1h)", "잔업1", 2.5),
    OVERTIME("잔업(2h)", "잔업2", 3.5),
    EARLY_OVERTIME_1("조출+잔업(1h)", "조출잔1", 3.5),
    EARLY_OVERTIME("조출+잔업(2h)", "조출잔2", 4.5),
    CAN_OVERTIME("캔잔업", "캔잔업", 3.5),
    EARLY_CAN("조출+캔잔업", "조출캔", 4.5),
    NIGHT("야간근무(10.5h)", "야간10.5", 10.5),
    NIGHT_4("야간근무(4h)", "야간4", 4.0),
    HOLIDAY_WORK("휴일근무", "휴일근무", 12.0),
    EXTRA_OT("추가 잔업", "추가잔업", 0.0, custom = true),
}

/** 반차 날 기본근무 시간 */
const val HALF_DAY_HOURS = 4.0

/** 근무지역 */
enum class WorkLocation(val label: String) {
    OFFICE("사무실"),
    CANPET("캔&펫트라인"),
    BOTTLE("병라인"),
    KEG("캐그라인"),
    UNLOAD("캔&병 하차"),
    MATERIAL("자재투입"),
    EXPORT("수출"),
    LOADING("상차장"),
    SOJU("소주상하차&선별"),
    BEER("맥주하차&선별"),
    RETURN("환입"),
    FLIP("제품 뒤집기"),
    ETC("기타"),
}

/**
 * 휴가 (모두 유급휴무). annual = 연차에서 차감하는지
 * 연차·여름·겨울·경조휴가는 기본근무 없음, 반차는 기본 4h
 */
enum class Leave(val label: String, val short: String, val days: Double, val annual: Boolean) {
    FULL("연차", "연차", 1.0, true),
    HALF("반차", "반차", 0.5, true),
    SUMMER("여름휴가", "여름", 1.0, false),
    WINTER("겨울휴가", "겨울", 1.0, false),
    FAMILY("경조휴가", "경조", 1.0, false),
}

/** 하루 근무 기록 */
data class DayRecord(
    val date: LocalDate,
    val baseWork: Boolean,
    /** 고른 추가근무 항목 (여러 개 가능) */
    val extras: List<ExtraWork> = emptyList(),
    val memo: String = "",
    /** 추가 잔업 시간: 다른 항목과 함께 더해짐 */
    val customHours: Double = 0.0,
    val location: WorkLocation? = null,
    /** '기타' 근무지역 직접 입력 */
    val locationText: String = "",
    val leave: Leave? = null,
) {
    val baseHours: Double
        get() = when {
            !baseWork -> 0.0
            leave == Leave.HALF -> HALF_DAY_HOURS
            else -> BASE_HOURS
        }
    /** 통계용 근무지역 이름 (기타는 입력한 글자 포함) */
    val locationName: String
        get() = when {
            location == null -> ""
            location == WorkLocation.ETC && locationText.isNotBlank() -> "기타: $locationText"
            else -> location.label
        }
    /** 연차에서 차감하는 일수 (연차·반차만) */
    val leaveDays: Double get() = if (leave?.annual == true) leave.days else 0.0
    /** 유급휴가 일수 (모든 휴가) */
    val paidLeaveDays: Double get() = leave?.days ?: 0.0
    /** 고른 항목의 시간 (추가 잔업 제외) */
    val itemHours: Double get() = extras.filter { !it.custom }.sumOf { it.hours }
    val hasExtra: Boolean get() = extras.isNotEmpty() || customHours > 0
    val extraHours: Double get() = itemHours + customHours
    val totalHours: Double get() = baseHours + extraHours
}

/** 0.5 단위로 맞추고 0.5 ~ 16 범위로 제한 */
fun clampHours(h: Double): Double = (Math.round(h * 2) / 2.0).coerceIn(0.5, 16.0)

/** 추가 잔업 시간: 0 ~ 16, 0.5 단위 */
fun clampAddHours(h: Double): Double = (Math.round(h * 2) / 2.0).coerceIn(0.0, 16.0)

/** 8.0 -> "8", 3.5 -> "3.5" */
fun hoursNumber(h: Double): String =
    if (h % 1.0 == 0.0) h.toLong().toString() else String.format(Locale.US, "%.1f", h)

/** 8.0 -> "8h", 3.5 -> "3.5h" */
fun formatHours(h: Double): String = hoursNumber(h) + "h"

/** 근무지역별 (이름, 일수, 근무시간). 지역을 안 고른 근무일은 '미지정' */
fun locationStats(records: List<DayRecord>): List<Triple<String, Int, Double>> {
    val order = WorkLocation.entries.filter { it != WorkLocation.ETC }.map { it.label }
    val map = linkedMapOf<String, Pair<Int, Double>>()
    order.forEach { map[it] = 0 to 0.0 }
    records.forEach { r ->
        val name = r.locationName.ifBlank { if (r.totalHours > 0) "미지정" else return@forEach }
        val (d, h) = map[name] ?: (0 to 0.0)
        map[name] = (d + 1) to (h + r.totalHours)
    }
    return map.filter { it.value.first > 0 }.map { Triple(it.key, it.value.first, it.value.second) }
}

/** 유급휴무 집계: 평일 공휴일(근무 안 한 날) + 휴가 종류별 일수 */
data class PaidOff(
    val holidays: Int,
    val holidayWorked: Int,
    val byLeave: Map<Leave, Double>,
) {
    val total: Double get() = holidays + byLeave.values.sum()

    companion object {
        fun of(records: List<DayRecord>, from: LocalDate, to: LocalDate): PaidOff {
            val byDate = records.associateBy { it.date }
            var hol = 0
            var worked = 0
            Holidays.map.keys.filter { !it.isBefore(from) && !it.isAfter(to) && Holidays.isWeekday(it) }.forEach { d ->
                val r = byDate[d]
                if (r != null && r.totalHours > 0 && r.leave == null) worked++ else if (r?.leave == null) hol++
            }
            val by = Leave.entries.associateWith { l -> records.filter { it.leave == l }.sumOf { it.paidLeaveDays } }
            return PaidOff(hol, worked, by)
        }
    }
}

/** 한 달(또는 임의 기간) 집계 */
data class Summary(
    val workDays: Int,
    val baseDays: Int,
    val baseHours: Double,
    val extraHours: Double,
    val extraCounts: Map<ExtraWork, Int>,
    val extraHoursBy: Map<ExtraWork, Double>,
) {
    /** 화면·CSV에 보여줄 항목: 현재 항목 + 기록이 있는 예전 항목 */
    val shownTypes: List<ExtraWork>
        get() = ExtraWork.entries.filter { !it.old || (extraCounts[it] ?: 0) > 0 }

    val totalHours: Double get() = baseHours + extraHours

    companion object {
        fun of(records: List<DayRecord>): Summary {
            val counts = ExtraWork.entries.associateWith { type ->
                if (type.custom) records.count { it.customHours > 0 } else records.count { type in it.extras }
            }
            return Summary(
                workDays = records.count { it.totalHours > 0 },
                baseDays = records.count { it.baseWork },
                baseHours = records.sumOf { it.baseHours },
                extraHours = records.sumOf { it.extraHours },
                extraCounts = counts,
                extraHoursBy = ExtraWork.entries.associateWith { type ->
                    if (type.custom) records.sumOf { it.customHours }
                    else records.count { type in it.extras } * type.hours
                },
            )
        }
    }
}
