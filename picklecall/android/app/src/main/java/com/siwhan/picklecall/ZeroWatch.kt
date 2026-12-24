package com.siwhan.picklecall

/**
 * 마이크 소리가 전부 0일 때 '끊긴 것'인지 '조용한 것'인지 가린다 (0.1초마다 한 번 부른다)
 * - 끊긴 마이크는 다시 열기 전에는 소리가 돌아오지 않는다
 * - 조용할 때 0을 보내는 휴대폰은 다시 열지 않아도 소리가 저절로 돌아온다 → 세 번 보면 '조용한 것'으로 안다
 * (2026-12-24 22:25~22:34: 조용한 것을 끊김으로 보고 몇 초마다 마이크를 다시 열던 문제)
 */
class ZeroWatch(known: Boolean = false) {
    private var run = 0
    private var tries = 0
    private var since = 0      // 마지막으로 다시 연 뒤 지난 시간
    private var proofs = if (known) 3 else 0   // 지난번에 확인했으면 켤 때마다 다시 배우지 않는다
    private var blocked = false
    /** 조용할 때 0을 보내는 휴대폰으로 확인됨 */
    val quiet get() = proofs >= 3
    /** 방금 끊겼다고 본 길이(초) */
    var lastSec = 0.0; private set

    fun reset() { run = 0; tries = 0; since = 0 }

    /** true면 마이크를 다시 열어야 한다. silenced: 휴대폰이 다른 앱에 마이크를 줬는지 */
    fun tick(dead: Boolean, silenced: () -> Boolean): Boolean {
        since++
        if (!dead) {
            if (run >= 8 && since > run + 10 && !blocked && proofs < 3) proofs++
            run = 0; blocked = false
            if (since > 6000) tries = 0
            return false
        }
        run++
        if (run == 5 || run % 50 == 0) blocked = blocked || silenced()
        val limit = if (quiet) (if (tries == 0) 600 else 3000) else intArrayOf(50, 150, 600, 3000)[minOf(tries, 3)]
        if (run < limit) return false
        if (silenced()) { blocked = true; return false }
        lastSec = run / 10.0
        run = 0; tries++; since = 0
        return true
    }
}
