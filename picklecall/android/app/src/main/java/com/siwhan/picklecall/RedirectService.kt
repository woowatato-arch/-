package com.siwhan.picklecall

import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.telecom.CallRedirectionService
import android.telecom.PhoneAccountHandle
import org.json.JSONObject

/** 연락처 '피클'(통화)·'스피커'(스피커 통화)에 넣는 번호. 010-0으로 시작하는 번호는 쓰는 사람이 없다 */
object Dial {
    const val CALL = "01000000000"
    const val SPK = "01000000001"
    /** 이 앱이 가로챌 번호인지. 해외에서는 앞에 82나 0082가 붙으므로 끝 10자리를 본다 */
    fun kind(raw: String): String? {
        val d = raw.filter { it.isDigit() }
        if (d.length !in 10..16) return null
        return when (d.takeLast(10)) { CALL.drop(1) -> "call"; SPK.drop(1) -> "callSpk"; else -> null }
    }
}

/**
 * "하이 빅스비, 피클한테 전화해줘" (2026-12-25)
 * 빅스비는 연락처 이름을 잘 찾는다. 연락처의 정해 둔 번호로 전화가 나가려 하면 취소하고 피클 통화를 시작한다.
 * - 가로채는 번호는 위의 두 개뿐이다. 사용자가 바꿀 수 없게 해서 진짜 사람에게 거는 전화를 가로챌 일이 없다
 * - 다른 전화는 그대로 통과시키고, 번호를 기록하거나 저장하지 않는다
 */
class RedirectService : CallRedirectionService() {
    override fun onPlaceCall(handle: Uri, initialPhoneAccount: PhoneAccountHandle, allowInteractiveResponse: Boolean) {
        val kind = try { Dial.kind(handle.schemeSpecificPart.orEmpty()) } catch (_: Exception) { null }
        if (kind == null) { placeCallUnmodified(); return }
        cancelCall()   // 무엇이 잘못돼도 가짜 번호로 전화가 나가지 않게 가장 먼저 멈춘다
        val app = applicationContext
        // 전화 화면이 닫힌 뒤에 피클을 띄운다. 함께 하면 전화 화면이 피클을 덮을 수 있다
        Handler(Looper.getMainLooper()).postDelayed({ start(app, kind) }, 900)
    }

    private fun start(app: android.content.Context, kind: String) {
        val p = Prefs(app)
        val who = if (kind == "callSpk") "스피커" else "피클"
        fun note(t: String, ok: Boolean) { p.log("call", "연락처 ‘$who’로 건 전화를 멈추고 $t", null, ok); Bus.emit(JSONObject().put("type", "log")) }
        if (TapService.targetInCall(p.targetPkg) == true) { note("두었어요 · 이미 피클과 통화 중이에요", true); return }
        if (!TapService.enabled(app)) {
            note("더 하지 못했어요 · ‘버튼 자동 누르기’가 꺼져 있어요", false)
            Actions.failBeep(app, force = true)
            Speaker.say(app, "버튼 자동 누르기 권한이 꺼져 있어요. 접근성 설정에서 켜 주세요") { Speaker.close() }
            return
        }
        note("피클 통화를 시작해요", true)
        Actions.fire(app, kind)
    }
}
