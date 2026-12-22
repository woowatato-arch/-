package com.siwhan.picklecall

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * 개발자 화면 잠금 (앱 전용 비밀번호)
 * - 숫자 그대로는 저장하지 않는다: 무작위 소금값 + 2만 번 반복한 SHA-256 암호값만 저장
 * - 저장 위치: 백업에서 빠지는 picklecall_secret
 * - 5번 틀리면 30초 잠금, 그 뒤로 틀릴 때마다 잠금 시간 2배 (최대 30분)
 */
object DevLock {
    private fun sp(c: Context) = c.getSharedPreferences("picklecall_secret", Context.MODE_PRIVATE)

    fun hasPin(c: Context) = sp(c).contains("devHash")

    private fun hash(salt: String, pin: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        var b = (salt + ":" + pin).toByteArray()
        repeat(20000) { b = md.digest(b) }
        return b.joinToString("") { "%02x".format(it) }
    }

    /** 4~6자리 숫자만 허용 */
    fun setPin(c: Context, pin: String): Boolean {
        if (!Regex("^\\d{4,6}$").matches(pin)) return false
        val r = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val salt = r.joinToString("") { "%02x".format(it) }
        sp(c).edit().putString("devSalt", salt).putString("devHash", hash(salt, pin))
            .putInt("devFails", 0).putLong("devLockUntil", 0).apply()
        return true
    }

    /** 결과: ok=맞음, wait=잠금 남은 초, left=잠기기까지 남은 횟수 */
    fun check(c: Context, pin: String): Triple<Boolean, Int, Int> {
        val s = sp(c); val now = System.currentTimeMillis()
        val until = s.getLong("devLockUntil", 0)
        if (now < until) return Triple(false, ((until - now) / 1000 + 1).toInt(), 0)
        val salt = s.getString("devSalt", null) ?: return Triple(false, 0, 0)
        val ok = MessageDigest.isEqual(hash(salt, pin).toByteArray(), (s.getString("devHash", "") ?: "").toByteArray())
        if (ok) { s.edit().putInt("devFails", 0).putInt("devRound", 0).apply(); return Triple(true, 0, 5) }
        val fails = s.getInt("devFails", 0) + 1
        if (fails >= 5) {
            val round = s.getInt("devRound", 0)
            val sec = minOf(30L shl round, 1800L)
            s.edit().putInt("devFails", 0).putInt("devRound", round + 1).putLong("devLockUntil", now + sec * 1000).apply()
            return Triple(false, sec.toInt(), 0)
        }
        s.edit().putInt("devFails", fails).apply()
        return Triple(false, 0, 5 - fails)
    }
}
