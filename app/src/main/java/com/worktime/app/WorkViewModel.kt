package com.worktime.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import java.time.LocalDate
import java.time.YearMonth

class WorkViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = WorkRepository(app)

    var records by mutableStateOf(repo.loadAll())
        private set

    /** 달력·통계 화면이 공유하는 현재 월 */
    var month by mutableStateOf(YearMonth.now())
        private set

    // ===== 연차 =====
    private val leaveRepo = LeaveRepository(app)
    private var leaveData by mutableStateOf(leaveRepo.load())

    fun leaveYear(year: Int): LeaveYear = leaveData[year] ?: LeaveYear()

    fun saveLeaveYear(year: Int, ly: LeaveYear) {
        leaveData = leaveData + (year to ly)
        leaveRepo.save(leaveData)
    }

    // ===== 예상 급여 =====
    private val payRepo = PayRepository(app)

    var paySettings by mutableStateOf(payRepo.loadSettings())
        private set

    private var payMonths by mutableStateOf(mapOf<YearMonth, PayMonth>())

    fun payMonth(ym: YearMonth): PayMonth = payMonths[ym] ?: payRepo.loadMonth(ym)

    fun savePaySettings(s: PaySettings) {
        paySettings = s
        payRepo.saveSettings(s)
    }

    fun savePayMonth(ym: YearMonth, m: PayMonth) {
        payMonths = payMonths + (ym to m)
        payRepo.saveMonth(ym, m)
    }

    fun prevMonth() { month = month.minusMonths(1) }
    fun nextMonth() { month = month.plusMonths(1) }
    fun thisMonth() { month = YearMonth.now() }
    fun goToMonth(ym: YearMonth) { month = ym }

    fun save(record: DayRecord) {
        records = records + (record.date to record)
        repo.saveAll(records)
    }

    fun delete(date: LocalDate) {
        records = records - date
        repo.saveAll(records)
    }

    fun recordsOf(ym: YearMonth): List<DayRecord> =
        records.values.filter { YearMonth.from(it.date) == ym }.sortedBy { it.date }

    fun recordsOfYear(year: Int): List<DayRecord> =
        records.values.filter { it.date.year == year }.sortedBy { it.date }

    /** ym == null 이면 전체 기록 */
    fun exportCsv(uri: Uri, ym: YearMonth?): Boolean {
        val list = if (ym == null) records.values.sortedBy { it.date } else recordsOf(ym)
        return write(uri, WorkRepository.toCsv(list))
    }

    fun exportBackup(uri: Uri): Boolean = write(uri, WorkRepository.toJson(records.values))

    /** 백업 파일의 기록을 현재 기록에 합칩니다(같은 날짜는 백업 내용으로 덮어씀). 실패 시 null */
    fun importBackup(uri: Uri): Int? = runCatching {
        val text = getApplication<Application>().contentResolver
            .openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
        val imported = WorkRepository.parseJson(text)
        records = records + imported
        repo.saveAll(records)
        imported.size
    }.getOrNull()

    private fun write(uri: Uri, text: String): Boolean = runCatching {
        getApplication<Application>().contentResolver.openOutputStream(uri, "w")!!.use {
            it.write(text.toByteArray(Charsets.UTF_8))
        }
    }.isSuccess
}
