package com.worktime.app

import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 공휴일 (관공서의 공휴일에 관한 규정, 대체공휴일·선거일 포함, 2025~2027년)
 * 값: (달력 표시용 짧은 이름, 전체 이름)
 * 2028년 이후는 우주항공청 월력요항이 나오면 여기에 추가하세요.
 */
object Holidays {
    val map: Map<LocalDate, Pair<String, String>> = mapOf(
        LocalDate.of(2025, 1, 1) to ("신정" to "신정"),
        LocalDate.of(2025, 1, 27) to ("임시공휴일" to "임시공휴일"),
        LocalDate.of(2025, 1, 28) to ("설날" to "설날 연휴"),
        LocalDate.of(2025, 1, 29) to ("설날" to "설날"),
        LocalDate.of(2025, 1, 30) to ("설날" to "설날 연휴"),
        LocalDate.of(2025, 3, 1) to ("삼일절" to "삼일절"),
        LocalDate.of(2025, 3, 3) to ("대체휴일" to "대체공휴일(삼일절)"),
        LocalDate.of(2025, 5, 1) to ("근로자의날" to "근로자의 날"),
        LocalDate.of(2025, 5, 5) to ("어린이날" to "어린이날·부처님오신날"),
        LocalDate.of(2025, 5, 6) to ("대체휴일" to "대체공휴일"),
        LocalDate.of(2025, 6, 3) to ("대선" to "제21대 대통령선거"),
        LocalDate.of(2025, 6, 6) to ("현충일" to "현충일"),
        LocalDate.of(2025, 8, 15) to ("광복절" to "광복절"),
        LocalDate.of(2025, 10, 3) to ("개천절" to "개천절"),
        LocalDate.of(2025, 10, 5) to ("추석" to "추석 연휴"),
        LocalDate.of(2025, 10, 6) to ("추석" to "추석"),
        LocalDate.of(2025, 10, 7) to ("추석" to "추석 연휴"),
        LocalDate.of(2025, 10, 8) to ("대체휴일" to "대체공휴일(추석)"),
        LocalDate.of(2025, 10, 9) to ("한글날" to "한글날"),
        LocalDate.of(2025, 12, 25) to ("성탄절" to "성탄절"),
        LocalDate.of(2026, 1, 1) to ("신정" to "신정"),
        LocalDate.of(2026, 2, 16) to ("설날" to "설날 연휴"),
        LocalDate.of(2026, 2, 17) to ("설날" to "설날"),
        LocalDate.of(2026, 2, 18) to ("설날" to "설날 연휴"),
        LocalDate.of(2026, 3, 1) to ("삼일절" to "삼일절"),
        LocalDate.of(2026, 3, 2) to ("대체휴일" to "대체공휴일(삼일절)"),
        LocalDate.of(2026, 5, 1) to ("노동절" to "노동절"),
        LocalDate.of(2026, 5, 5) to ("어린이날" to "어린이날"),
        LocalDate.of(2026, 5, 24) to ("부처님날" to "부처님오신날"),
        LocalDate.of(2026, 5, 25) to ("대체휴일" to "대체공휴일(부처님오신날)"),
        LocalDate.of(2026, 6, 3) to ("지방선거" to "전국동시지방선거"),
        LocalDate.of(2026, 6, 6) to ("현충일" to "현충일"),
        LocalDate.of(2026, 7, 17) to ("제헌절" to "제헌절"),
        LocalDate.of(2026, 8, 15) to ("광복절" to "광복절"),
        LocalDate.of(2026, 8, 17) to ("대체휴일" to "대체공휴일(광복절)"),
        LocalDate.of(2026, 9, 24) to ("추석" to "추석 연휴"),
        LocalDate.of(2026, 9, 25) to ("추석" to "추석"),
        LocalDate.of(2026, 9, 26) to ("추석" to "추석 연휴"),
        LocalDate.of(2026, 10, 3) to ("개천절" to "개천절"),
        LocalDate.of(2026, 10, 5) to ("대체휴일" to "대체공휴일(개천절)"),
        LocalDate.of(2026, 10, 9) to ("한글날" to "한글날"),
        LocalDate.of(2026, 12, 25) to ("성탄절" to "성탄절"),
        LocalDate.of(2027, 1, 1) to ("신정" to "신정"),
        LocalDate.of(2027, 2, 6) to ("설날" to "설날 연휴"),
        LocalDate.of(2027, 2, 7) to ("설날" to "설날"),
        LocalDate.of(2027, 2, 8) to ("설날" to "설날 연휴"),
        LocalDate.of(2027, 2, 9) to ("대체휴일" to "대체공휴일(설날)"),
        LocalDate.of(2027, 3, 1) to ("삼일절" to "삼일절"),
        LocalDate.of(2027, 5, 1) to ("노동절" to "노동절"),
        LocalDate.of(2027, 5, 3) to ("대체휴일" to "대체공휴일(노동절)"),
        LocalDate.of(2027, 5, 5) to ("어린이날" to "어린이날"),
        LocalDate.of(2027, 5, 13) to ("부처님날" to "부처님오신날"),
        LocalDate.of(2027, 6, 6) to ("현충일" to "현충일"),
        LocalDate.of(2027, 7, 17) to ("제헌절" to "제헌절"),
        LocalDate.of(2027, 7, 19) to ("대체휴일" to "대체공휴일(제헌절)"),
        LocalDate.of(2027, 8, 15) to ("광복절" to "광복절"),
        LocalDate.of(2027, 8, 16) to ("대체휴일" to "대체공휴일(광복절)"),
        LocalDate.of(2027, 9, 14) to ("추석" to "추석 연휴"),
        LocalDate.of(2027, 9, 15) to ("추석" to "추석"),
        LocalDate.of(2027, 9, 16) to ("추석" to "추석 연휴"),
        LocalDate.of(2027, 10, 3) to ("개천절" to "개천절"),
        LocalDate.of(2027, 10, 4) to ("대체휴일" to "대체공휴일(개천절)"),
        LocalDate.of(2027, 10, 9) to ("한글날" to "한글날"),
        LocalDate.of(2027, 10, 11) to ("대체휴일" to "대체공휴일(한글날)"),
        LocalDate.of(2027, 12, 25) to ("성탄절" to "성탄절"),
        LocalDate.of(2027, 12, 27) to ("대체휴일" to "대체공휴일(성탄절)"),
    )

    fun of(date: LocalDate): Pair<String, String>? = map[date]

    fun isWeekday(date: LocalDate): Boolean =
        date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY
}
