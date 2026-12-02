package com.worktime.app

import java.time.LocalDate
import java.util.Locale

/** 기본근무: 하루 8시간 (08:30 ~ 17:30) */
const val BASE_HOURS = 8.0
const val BASE_TIME_TEXT = "08:30 ~ 17:30"

/**
 * 추가근무 항목 (하루에 하나만 선택)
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
    NIGHT("야간근무", "야간", 7.0),
    HOLIDAY_WORK("휴무근무", "휴무근무", 12.0),
    EXTRA_OT("추가 잔업", "추가잔업", 0.0, custom = true),
}

/** 하루 근무 기록 */
data class DayRecord(
    val date: LocalDate,
    val baseWork: Boolean,
    val extra: ExtraWork?,
    val memo: String = "",
    /** 추가 잔업 시간: 다른 항목과 함께 더해짐 */
    val customHours: Double = 0.0,
) {
    val baseHours: Double get() = if (baseWork) BASE_HOURS else 0.0
    /** 고른 항목의 시간 (추가 잔업 제외) */
    val itemHours: Double get() = if (extra == null || extra.custom) 0.0 else extra.hours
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
                if (type.custom) records.count { it.customHours > 0 } else records.count { it.extra == type }
            }
            return Summary(
                workDays = records.count { it.totalHours > 0 },
                baseDays = records.count { it.baseWork },
                baseHours = records.sumOf { it.baseHours },
                extraHours = records.sumOf { it.extraHours },
                extraCounts = counts,
                extraHoursBy = ExtraWork.entries.associateWith { type ->
                    if (type.custom) records.sumOf { it.customHours }
                    else records.filter { it.extra == type }.sumOf { it.itemHours }
                },
            )
        }
    }
}
