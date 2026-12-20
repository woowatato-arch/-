package com.siwhan.earphone

/** 촬영(22) 신호가 사용자가 버튼으로 찍은 것인지, 앱이 22 31로 요청한 것인지 구분 */
class ShotTracker(private val now: () -> Long = System::currentTimeMillis) {
    private var requestedAt = Long.MIN_VALUE / 2

    fun appRequested() { requestedAt = now() }

    /** 사용자가 찍었으면 true. 앱 요청 뒤 5초 안이면 false(그리고 요청 표시를 지움) */
    fun onShot22(): Boolean {
        val mine = now() - requestedAt in 0..5_000
        if (mine) requestedAt = Long.MIN_VALUE / 2
        return !mine
    }
}
