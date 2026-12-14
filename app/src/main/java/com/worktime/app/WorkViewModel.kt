package com.worktime.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject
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
        push("leave")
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
        push("settings")
    }

    fun savePayMonth(ym: YearMonth, m: PayMonth) {
        payMonths = payMonths + (ym to m)
        payRepo.saveMonth(ym, m)
        push("pay-$ym")
    }

    fun prevMonth() { month = month.minusMonths(1) }
    fun nextMonth() { month = month.plusMonths(1) }
    fun thisMonth() { month = YearMonth.now() }
    fun goToMonth(ym: YearMonth) { month = ym }

    fun save(record: DayRecord) {
        records = records + (record.date to record)
        repo.saveAll(records)
        push("m" + YearMonth.from(record.date))
    }

    fun delete(date: LocalDate) {
        records = records - date
        repo.saveAll(records)
        push("m" + YearMonth.from(date))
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
        imported.keys.map { YearMonth.from(it) }.toSet().forEach { push("m$it") }
        imported.size
    }.getOrNull()

    private fun write(uri: Uri, text: String): Boolean = runCatching {
        getApplication<Application>().contentResolver.openOutputStream(uri, "w")!!.use {
            it.write(text.toByteArray(Charsets.UTF_8))
        }
    }.isSuccess

    // ===== Supabase 계정 동기화 =====
    private val cloud = CloudSync(app)

    /** 로그인한 이메일 (null = 로그인 안 함) */
    var account by mutableStateOf(if (cloud.loggedIn) cloud.email ?: "" else null)
        private set

    var syncMessage by mutableStateOf("")
        private set

    var busy by mutableStateOf(false)
        private set

    private var lastEdit = 0L
    private var syncJob: Job? = null

    /** 서버에 보낼 문서 내용 (웹앱과 같은 형식) */
    private fun docBody(id: String): JSONObject = when {
        id == "settings" -> CloudCodec.settingsJson(paySettings)
        id == "leave" -> CloudCodec.leaveJson(leaveData)
        id.startsWith("pay-") -> CloudCodec.payMonthJson(payMonth(YearMonth.parse(id.removePrefix("pay-"))))
        else -> CloudCodec.monthJson(recordsOf(YearMonth.parse(id.removePrefix("m"))))
    }

    private fun push(id: String) {
        if (!cloud.loggedIn) return
        lastEdit = System.currentTimeMillis()
        val body = docBody(id)
        viewModelScope.launch {
            try {
                cloud.upsert(id, body)
                cloud.clearDirty(id)
            } catch (e: CloudException) {
                cloud.markDirty(id)
                if (e.auth) loggedOut(e.message ?: "")
            } catch (e: Exception) {
                cloud.markDirty(id)
                syncMessage = "인터넷 연결이 안 돼 폰에 먼저 저장했어요 · 연결되면 자동으로 보내요"
            }
        }
    }

    private fun loggedOut(msg: String) {
        account = null
        syncMessage = msg
    }

    /** 서버 내용 받아오기. 앱을 열 때마다, 그리고 '지금 동기화'를 누를 때 */
    fun sync(manual: Boolean = false) {
        if (!cloud.loggedIn || syncJob?.isActive == true) return
        if (manual) lastEdit = 0
        syncJob = viewModelScope.launch {
            busy = true
            try {
                for (id in cloud.dirty()) {
                    cloud.upsert(id, docBody(id))
                    cloud.clearDirty(id)
                }
                if (System.currentTimeMillis() - lastEdit < 4000) return@launch
                val docs = cloud.fetchAll()
                if (System.currentTimeMillis() - lastEdit < 4000) return@launch

                val newRecords = mutableMapOf<LocalDate, DayRecord>()
                val newMonths = mutableMapOf<YearMonth, PayMonth>()
                var newSettings: PaySettings? = null
                var newLeave: Map<Int, LeaveYear>? = null
                docs.forEach { (id, data) ->
                    when {
                        id == "settings" -> newSettings = CloudCodec.settingsFrom(data)
                        id == "leave" -> newLeave = CloudCodec.leaveFrom(data)
                        id.startsWith("pay-") -> runCatching { YearMonth.parse(id.removePrefix("pay-")) }.getOrNull()
                            ?.let { newMonths[it] = CloudCodec.payMonthFrom(data) }
                        id.startsWith("m") -> runCatching { YearMonth.parse(id.removePrefix("m")) }.getOrNull()
                            ?.let { ym -> CloudCodec.monthFrom(ym, data).forEach { newRecords[it.date] = it } }
                    }
                }

                // 처음 로그인: 폰에만 있던 기록을 계정으로 옮김 (계정에 없는 것만)
                val up = mutableSetOf<String>()
                if (!cloud.migrated) {
                    records.forEach { (d, r) ->
                        if (d !in newRecords) { newRecords[d] = r; up += "m" + YearMonth.from(d) }
                    }
                    if (newSettings == null && payRepo.hasSettings()) up += "settings"
                    payRepo.allMonths().forEach { (ym, m) ->
                        if (ym !in newMonths) { newMonths[ym] = m; up += "pay-$ym" }
                    }
                    if (newLeave == null && leaveData.isNotEmpty()) up += "leave"
                }

                records = newRecords
                repo.saveAll(records)
                newSettings?.let { paySettings = it; payRepo.saveSettings(it) }
                newMonths.forEach { (ym, m) -> payRepo.saveMonth(ym, m) }
                payMonths = payMonths + newMonths
                newLeave?.let { leaveData = it; leaveRepo.save(it) }

                for (id in up) cloud.upsert(id, docBody(id))
                cloud.migrated = true
                syncMessage = if (up.isNotEmpty()) "폰에 있던 기록을 계정으로 옮겼어요 · 웹과 같은 기록"
                else "계정에 저장됨 · 웹과 같은 기록"
            } catch (e: CloudException) {
                if (e.auth) loggedOut(e.message ?: "") else syncMessage = e.message ?: ""
            } catch (e: Exception) {
                syncMessage = "서버에 연결하지 못했어요 · 폰에 저장해 두고 다시 보내요"
            } finally {
                busy = false
            }
        }
    }

    fun signIn(email: String, password: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            busy = true
            val err = cloud.signIn(email.trim(), password)
            busy = false
            if (err != null) { onError(err); return@launch }
            account = cloud.email ?: email.trim()
            cloud.migrated = false
            sync(manual = true)
        }
    }

    fun signUp(email: String, password: String, onMessage: (String) -> Unit) {
        viewModelScope.launch {
            busy = true
            val r = cloud.signUp(email.trim(), password)
            busy = false
            when (r) {
                is SignUpResult.LoggedIn -> {
                    account = cloud.email ?: email.trim()
                    cloud.migrated = false
                    sync(manual = true)
                }
                is SignUpResult.NeedConfirm -> onMessage(
                    "확인 메일을 보냈어요 (안 보이면 스팸함 확인).\n" +
                        "① 메일의 'Confirm your mail' 링크를 누르세요. '사이트에 연결할 수 없음' 화면이 나와도 확인은 끝난 거예요.\n" +
                        "② 앱으로 돌아와 '처음이에요'가 아니라 '로그인'을 누르세요."
                )
                is SignUpResult.AlreadyExists -> onMessage("이미 가입된 이메일이에요. '처음이에요'가 아니라 '로그인'을 눌러 주세요.")
                is SignUpResult.Error -> onMessage(r.message)
            }
        }
    }

    /** 못 보낸 기록이 있으면 false */
    fun signOut(): Boolean {
        if (cloud.dirty().isNotEmpty()) return false
        viewModelScope.launch { cloud.signOut() }
        account = null
        syncMessage = ""
        return true
    }
}
