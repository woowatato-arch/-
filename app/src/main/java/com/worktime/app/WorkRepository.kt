package com.worktime.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** 근무 기록을 기기 내부(SharedPreferences)에 JSON으로 저장 */
class WorkRepository(context: Context) {

    private val prefs = context.getSharedPreferences("work_records", Context.MODE_PRIVATE)

    fun loadAll(): Map<LocalDate, DayRecord> {
        val json = prefs.getString(KEY_RECORDS, null) ?: return emptyMap()
        return runCatching { parseJson(json) }.getOrDefault(emptyMap())
    }

    fun saveAll(records: Map<LocalDate, DayRecord>) {
        prefs.edit().putString(KEY_RECORDS, toJson(records.values)).apply()
    }

    companion object {
        private const val KEY_RECORDS = "records_json"

        fun toJson(records: Collection<DayRecord>): String {
            val arr = JSONArray()
            records.sortedBy { it.date }.forEach { r ->
                arr.put(
                    JSONObject()
                        .put("date", r.date.toString())
                        .put("base", r.baseWork)
                        .put("extra", r.extras.firstOrNull()?.name ?: JSONObject.NULL)
                        .put("extras", JSONArray(r.extras.map { it.name }))
                        .put("extraHours", r.extraHours)
                        .put("addHours", r.customHours)
                        .put("loc", r.location?.name ?: JSONObject.NULL)
                        .put("locText", r.locationText)
                        .put("leave", r.leave?.name?.lowercase() ?: JSONObject.NULL)
                        .put("memo", r.memo)
                )
            }
            return JSONObject()
                .put("app", "WorkTime")
                .put("version", 1)
                .put("records", arr)
                .toString(2)
        }

        /** 잘못된 형식이면 예외 발생 */
        fun parseJson(text: String): Map<LocalDate, DayRecord> {
            val arr = JSONObject(text).getJSONArray("records")
            val result = mutableMapOf<LocalDate, DayRecord>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val date = LocalDate.parse(o.getString("date"))
                val rawExtra = if (o.isNull("extra")) null
                else runCatching { ExtraWork.valueOf(o.getString("extra")) }.getOrNull()
                // 여러 개 고른 항목(extras). 예전 기록은 extra 하나 → 목록으로 옮김
                // 예전 '추가 잔업' 선택 기록은 추가 시간으로 옮김
                val arrExtras = o.optJSONArray("extras")
                val extras = if (arrExtras != null) {
                    (0 until arrExtras.length()).mapNotNull { runCatching { ExtraWork.valueOf(arrExtras.getString(it)) }.getOrNull() }
                } else {
                    listOfNotNull(rawExtra)
                }.filter { !it.custom }.distinct().sortedBy { it.ordinal }
                val add = when {
                    o.has("addHours") -> o.optDouble("addHours", 0.0)
                    rawExtra?.custom == true -> o.optDouble("extraHours", 0.0)
                    else -> 0.0
                }
                result[date] = DayRecord(
                    date = date,
                    baseWork = o.optBoolean("base", false),
                    extras = extras,
                    memo = o.optString("memo", ""),
                    customHours = clampAddHours(add),
                    location = if (o.isNull("loc")) null
                    else runCatching { WorkLocation.valueOf(o.getString("loc")) }.getOrNull(),
                    locationText = o.optString("locText", "").take(40),
                    leave = if (o.isNull("leave")) null
                    else runCatching { Leave.valueOf(o.getString("leave").uppercase()) }.getOrNull(),
                )
            }
            return result
        }

        /** 엑셀에서 한글이 깨지지 않도록 UTF-8 BOM 포함 */
        fun toCsv(records: List<DayRecord>): String {
            val sb = StringBuilder("﻿")
            sb.append("날짜,요일,근무지역,연차,기본근무(h),추가근무 항목,추가근무(h),합계(h),메모\n")
            records.sortedBy { it.date }.forEach { r ->
                val dow = r.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)
                sb.append(r.date).append(',')
                    .append(dow).append(',')
                    .append(csv(r.locationName)).append(',')
                    .append(r.leave?.label ?: "").append(',')
                    .append(hoursNumber(r.baseHours)).append(',')
                    .append(csv((r.extras.map { it.label } + listOfNotNull(if (r.customHours > 0) "추가 잔업 ${hoursNumber(r.customHours)}h" else null)).joinToString(" + "))).append(',')
                    .append(hoursNumber(r.extraHours)).append(',')
                    .append(hoursNumber(r.totalHours)).append(',')
                    .append(csv(r.memo)).append('\n')
            }
            val s = Summary.of(records)
            sb.append('\n')
            sb.append("합계,,,,").append(hoursNumber(s.baseHours)).append(",,")
                .append(hoursNumber(s.extraHours)).append(',')
                .append(hoursNumber(s.totalHours)).append(",\n")
            s.shownTypes.forEach { t ->
                val n = s.extraCounts[t] ?: 0
                sb.append(csv(t.label)).append(",,,,,").append(n).append("회,")
                    .append(hoursNumber(s.extraHoursBy[t] ?: 0.0)).append(",,\n")
            }
            sb.append("\n근무지역,일수,시간\n")
            locationStats(records).forEach { (name, days, hours) ->
                sb.append(csv(name)).append(',').append(days).append(',').append(hoursNumber(hours)).append('\n')
            }
            return sb.toString()
        }

        private fun csv(value: String): String {
            val needsQuote = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
            return if (needsQuote) "\"" + value.replace("\"", "\"\"") + "\"" else value
        }
    }
}
