package com.siwhan.picklecall

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/**
 * 이어폰 마이크로 듣기.
 * 무선 이어폰의 마이크는 통화용 연결을 켜야만 들어오고, 그동안 음악 소리가 나빠진다. 그래서
 *  · 이 앱에서 '이어폰 목소리'를 등록한 이어폰에서만 켠다 (차량·스마트 안경·시계에 통화가 걸린 것처럼 되지 않게)
 *  · 음악·영상이 나오면 끄고 휴대폰 마이크로 돌아간다. 통화가 시작돼도 바로 놓아 준다
 *  · 연결이 안 되면 휴대폰 마이크로 계속 듣고, 잠시 뒤 다시 해 본다
 * 듣기 스레드에서만 부른다.
 */
class EarMic(private val ctx: Context, private val p: Prefs, private val log: (String, Boolean) -> Unit) {
    companion object {
        val TYPES = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26 /* BLE_HEADSET */, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)
        private val WIRED = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)
        private const val MUSIC_ON = 2500L     // 이만큼 이어서 나오면 음악으로 본다 (짧은 알림음은 무시)
        private const val MUSIC_OFF = 20000L   // 이만큼 조용하면 다시 이어폰 마이크로

        fun nameOf(d: AudioDeviceInfo) = if (d.type in WIRED) "유선 이어폰" else d.productName?.toString()?.trim().orEmpty().ifEmpty { "이어폰" }

        /** 마이크를 쓸 수 있는 이어폰. any=false 면 목소리를 등록한 것만 */
        fun find(ctx: Context, p: Prefs, any: Boolean): AudioDeviceInfo? = try {
            if (Build.VERSION.SDK_INT < 31) null else {
                val l = ctx.getSystemService(AudioManager::class.java).availableCommunicationDevices.filter { it.type in TYPES }
                // 이어폰이 여러 개 연결돼 있으면 지금 소리가 나오는 것을 먼저 고른다
                val out = playing(ctx)
                val c = if (any) l else p.earNames.let { reg -> l.filter { nameOf(it) in reg } }
                c.firstOrNull { it.productName?.toString() == out } ?: c.firstOrNull()
            }
        } catch (_: Exception) { null }

        /** 지금 음악·영상 소리가 나가는 이어폰 이름 */
        private fun playing(ctx: Context): String? {
            if (Build.VERSION.SDK_INT >= 33) try {
                val a = android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).build()
                ctx.getSystemService(AudioManager::class.java).getAudioDevicesForAttributes(a).firstOrNull()?.productName?.toString()?.let { return it }
            } catch (_: Exception) {}
            return Actions.earDevice(ctx)?.productName?.toString()
        }
    }

    private enum class St { OFF, LINK, ON }
    private val am = ctx.getSystemService(AudioManager::class.java)
    private var st = St.OFF
    private var dev: AudioDeviceInfo? = null
    private var since = 0L
    private var failUntil = 0L
    private var fails = 0
    private var lastTick = 0L
    private var musicFrom = 0L
    private var musicLast = 0L
    private var music = false
    private var lastSwap = 0L

    /** 지금 이어폰 마이크로 들어야 하는 상태인지 */
    val on get() = st == St.ON
    /** 이어폰을 연결하는 중 (이때 낸 소리는 이어폰에서 안 들릴 수 있다) */
    val linking get() = st == St.LINK
    val name get() = dev?.let { nameOf(it) } ?: ""

    /**
     * 0.5초마다 상태를 본다. 마이크를 다시 열어야 하면 true
     * enroll: 이어폰 목소리 등록 중 / hold: 명령·목적지를 듣는 중이라 바꾸지 않음 / blocked: 통화 등으로 놓아야 함
     */
    fun tick(enroll: Boolean, hold: Boolean, blocked: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        val now = System.currentTimeMillis()
        if (blocked) { failUntil = maxOf(failUntil, now + 1500); return release() }
        if (now - lastTick < 500) return false
        lastTick = now
        if (am.isMusicActive) {
            if (musicFrom == 0L) musicFrom = now
            musicLast = now
            if (now - musicFrom > MUSIC_ON) music = true
        } else { musicFrom = 0L; if (now - musicLast > MUSIC_OFF) music = false }

        val found = if (enroll || (p.earMic && p.earNames.isNotEmpty())) find(ctx, p, enroll) else null
        val quiet = found != null && (enroll || !music || found.type in WIRED)
        val want = quiet && am.mode == AudioManager.MODE_NORMAL
        when (st) {
            St.OFF -> if (want && !hold && now > failUntil) {
                dev = found; since = now
                val ok = try { am.setCommunicationDevice(found!!) } catch (_: Exception) { false }
                if (ok) st = St.LINK else fail("휴대폰이 연결을 거절함")
            }
            St.LINK -> when {
                !want -> release()
                linked() -> if (!hold && now - since > 800) { st = St.ON; return true }
                now - since > 10000 -> fail("10초 안에 연결되지 않음")
            }
            St.ON -> when {
                found == null -> { val n = name; release(); if (!enroll) log(if (p.earMic && find(ctx, p, true)?.let { nameOf(it) } == n) "$n 목소리 등록을 마치지 않아 휴대폰 마이크로 들어요" else if (p.earMic) "$n 연결이 끊겨 휴대폰 마이크로 들어요" else "이어폰 마이크를 꺼서 휴대폰 마이크로 들어요", true); return true }
                // 다른 이어폰으로 바꿔 꼈다 → 놓고 새 이어폰으로 다시 연결한다
                !hold && nameOf(found) != name -> { release(); lastSwap = 0L; return true }
                !linked() -> { fail("이어폰이 통화 연결을 끊음"); return true }
                !want && !hold -> { release(); swap(if (music) "음악이나 영상이 나와서 휴대폰 마이크로 들어요" else "다른 앱이 소리를 써서 휴대폰 마이크로 들어요"); return true }
            }
        }
        return false
    }

    /** 곧 이어폰 마이크로 바뀔 상황인지 (등록한 이어폰이 연결돼 있고 음악·통화가 없음) */
    fun expected(): Boolean = Build.VERSION.SDK_INT >= 31 && p.earMic && p.earNames.isNotEmpty() && !music &&
        System.currentTimeMillis() > failUntil && am.mode != AudioManager.MODE_IN_CALL && find(ctx, p, false) != null

    private fun linked() = Build.VERSION.SDK_INT >= 31 && try { am.communicationDevice?.let { it.type == dev?.type } == true } catch (_: Exception) { false }

    /** 실제로 이어폰 마이크에서 소리가 들어오는 것을 확인했다 */
    fun confirmed() { fails = 0; swap("이어폰 마이크로 들어요 ($name)") }

    /** 음악을 켰다 껐다 할 때 기록이 넘치지 않게 1분에 한 번만 남긴다 */
    private fun swap(t: String) { val now = System.currentTimeMillis(); if (now - lastSwap > 60000) { lastSwap = now; log(t, true) } }

    /** 실패: 휴대폰 마이크로 돌아가고 점점 더 뜸하게 다시 해 본다 */
    fun fail(why: String) {
        val n = name
        release(); fails++
        failUntil = System.currentTimeMillis() + (if (fails < 3) 20000L else 300000L)
        log("이어폰 마이크를 쓰지 못해 휴대폰 마이크로 들어요 ($n · $why)", false)
    }
    /** 등록을 시작할 때는 기다리지 않고 바로 해 본다 */
    fun retryNow() { failUntil = 0L; fails = 0; lastTick = 0L }

    /** 이어폰 연결을 놓는다. 이어폰 마이크로 듣고 있었으면 true */
    fun release(): Boolean {
        val was = st == St.ON
        if (st != St.OFF && Build.VERSION.SDK_INT >= 31) try { am.clearCommunicationDevice() } catch (_: Exception) {}
        st = St.OFF
        return was
    }

    /** 녹음에 쓸 이어폰 입력 장치 */
    fun input(): AudioDeviceInfo? = try {
        val l = am.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == dev?.type }
        l.firstOrNull { nameOf(it) == name } ?: l.firstOrNull()
    } catch (_: Exception) { null }
}
