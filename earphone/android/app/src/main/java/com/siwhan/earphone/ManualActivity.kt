package com.siwhan.earphone

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 기능 설명서 화면.
 * ※ 앱 기능을 바꾸면 이 파일의 SECTIONS 와 VERSION 도 반드시 함께 고친다. (사용자 요청)
 */
class ManualActivity : Activity() {

    class Item(val title: String, val desc: String = "", val num: String? = null)
    class Section(val title: String, val items: List<Item>)

    companion object {
        const val VERSION = "v0.5 (2026-12-20)"

        val SECTIONS = listOf(
            Section("그림 번호 (제품 설명서 기준)", listOf(
                Item("카메라", "오른쪽 귀 앞. 영상 1080p 30fps", "1"),
                Item("오른쪽 버튼", "1번 사진 · 2번 영상 시작 · 3번 녹음 시작 · 짧게 멈춤 · 3초 켜기 · 5초 끄기 · 10초 초기화", "2"),
                Item("촬영 표시등", "사진·영상을 찍을 때 켜져요", "3"),
                Item("터치 영역", "1탭 재생/정지 · 2탭 다음 곡 · 3탭 이전 곡 · 앞으로 밀기 볼륨+ · 뒤로 밀기 볼륨-", "4"),
                Item("마이크", "목 뒤 띠 안쪽", "5"),
                Item("스피커", "귀 위에 걸리는 부분", "6"),
                Item("충전 단자", "자석 충전선을 붙여요", "7"),
            )),
            Section("처음 한 번 준비", listOf(
                Item("휴대폰에 이어폰 등록", "설정 → 연결 → 블루투스에서 이어폰을 먼저 연결해 두세요"),
                Item("GlassX 앱 강제 중지", "설정 → 애플리케이션 → GlassX → 강제 중지. 두 앱이 같이 켜져 있으면 결과가 섞여요"),
                Item("이어폰 고르기", "[이어폰 고르기]에서 등록된 기기 중 이어폰(Glasses_3154)을 고르세요. 처음 한 번만 하면 돼요"),
                Item("연결 (중요)", "이어폰의 BLE 이름은 등록된 이름(Glasses_3154)과 달라요. [주변 찾기]에서 ⭐ E12-… 기기를 한 번 고르면, 다음부터는 앱을 켤 때 자동으로 연결돼요"),
                Item("연결이 안 될 때 ①", "바로 연결이 안 되면 앱이 '자동 연결 대기'로 한 번 더 기다려요. 이때 이어폰 전원을 껐다 켜면 빨리 붙어요"),
                Item("연결이 안 될 때 ② 주변 찾기", "[주변 찾기]를 누르면 15초 동안 주변 BLE 기기를 모두 찾아요. ⭐ 표시가 이어폰 같아 보이는 기기예요. 골라서 연결하세요. 이어폰의 BLE 주소가 등록 주소와 다를 때 필요해요"),
                Item("연결이 안 될 때 ③", "그래도 안 되면 [이어폰 고르기] → '주소 직접 입력'"),
                Item("일반 블루투스(SPP) 확인", "BLE로 안 붙는 이어폰은 일반 블루투스 데이터 통로(SPP)를 쓰기도 해요. 버튼을 누르면 이어폰이 열어 둔 통로 목록을 기록하고, 데이터 통로를 고르면 연결해서 받은 신호를 기록해요. 음악·통화 통로는 건드리지 않아요"),
            )),
            Section("진단하기 (지금 버전의 주 기능)", listOf(
                Item("버튼·터치 시험", "연결 후 오른쪽 버튼 1·2·3번, 터치 1·2·3탭, 앞뒤 밀기를 하나씩 해 보세요"),
                Item("표시 남기기", "동작할 때마다 [표시 남기기]에서 방금 한 동작을 고르면 기록에서 찾기 쉬워요"),
                Item("터치 듣기", "[터치 듣기 켜기]를 누르면 터치 신호가 이 앱으로 오는지 기록해요. 다른 앱에서 음악이 나오면 신호는 그 앱으로 가요(정상)"),
                Item("사진", "이어폰이 사진을 블루투스로 보내면 자동으로 모아서 화면에 보여 주고 저장해요. 중간에 끊긴 사진은 버리거나 'incomplete' 이름으로 따로 저장해요"),
                Item("자주 쓰는 명령", "[자주 쓰는 명령]에서 GlassX가 쓰는 명령(배터리, 사진 찍기, 영상, 녹음, Wi-Fi 등)을 골라 [보내기]"),
                Item("명령 직접 보내기", "분석용이에요. '준비 완료'가 나온 뒤에만 보내져요. 보낼 곳을 고르고 헥스(예: AB 55 00 02 17 00 17)를 입력"),
                Item("기록 공유", "[기록 공유] → Claude를 골라 보내 주세요. 기록 파일 전체가 넘어가요"),
            )),
            Section("블루투스 HCI 로그 뜨는 법", listOf(
                Item("1. 개발자 옵션 켜기", "설정 → 휴대전화 정보 → 소프트웨어 정보 → 빌드번호 7번 누르기"),
                Item("2. 로그 켜기", "설정 → 개발자 옵션 → 블루투스 HCI 스누프 로그 → 사용. 블루투스를 껐다 켜기"),
                Item("3. GlassX로 동작", "GlassX에서 \"Hi Luma\"로 질문(사진 포함) 한 번, 버튼·터치를 하나씩"),
                Item("4. 버그 리포트", "개발자 옵션 → 버그 리포트 → 알림이 뜨면 공유 → Claude"),
            )),
            Section("알아 둘 점", listOf(
                Item("AI 대화는 다음 버전", "이 버전은 이어폰 신호를 분석하는 진단용이에요. AI 비서(호출어·터치 호출, Gemini)는 분석이 끝난 뒤 넣어요"),
                Item("개인정보", "기록에는 블루투스 신호만 남고 API 키는 들어가지 않아요"),
            )),
            Section("버전 기록", listOf(
                Item("v0.5 (2026-12-20)", "GlassX 블루투스 기록 분석 반영: 이어폰 BLE(E12-…)로 연결, 안경과 같은 통신 방식, 자주 쓰는 명령, 신호 이름 표시"),
                Item("v0.4.1 (2026-12-20)", "통로 연결 실패 이유를 기록, 통로마다 보안·보안 없음·UUID 뒤집기 순으로 시도, 마지막에 채널 1~12 직접 연결 시도"),
                Item("v0.4 (2026-12-20)", "앱을 켜면 일반 블루투스 데이터 통로로 자동 연결, 고르는 창 없이 제조사 통로부터 차례로 시도, '다시 연결'을 'BLE 연결'로 이름 변경"),
                Item("v0.3.2 (2026-12-20)", "통로 이름 정리(애플 iAP·PAN 네트워크), 제조사 전용 통로를 목록 맨 위에"),
                Item("v0.3.1 (2026-12-20)", "기록 창이 화면 아래 절반에 항상 보이게, BLE 대기 안내 문구 정리"),
                Item("v0.3 (2026-12-20)", "일반 블루투스(SPP) 통로 목록 확인과 연결, 받은 신호 기록, SPP로 명령 보내기"),
                Item("v0.2 (2026-12-20)", "주변 BLE 찾기(이어폰 진짜 BLE 주소 찾기), 연결 실패 시 자동 연결 대기, 블루투스 꺼짐 안내"),
                Item("v0.1 (2026-12-20)", "진단 앱: 등록 기기 바로 연결, 신호 원본 기록, 사진 모으기, 터치 듣기, 명령 보내기, 기록 공유, 기능 설명서"),
            )),
        )
    }

    private val ACCENT = MainActivity.ACCENT
    private val BG = MainActivity.BG
    private val CARD = MainActivity.CARD
    private val LINE = Color.parseColor("#2A2F3A")
    private val TEXT = MainActivity.TEXT
    private val SUB = MainActivity.SUB

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        val d = resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        fun round(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = px(r).toFloat() }
        fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD); setLineSpacing(0f, 1.25f)
        }

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(18), px(12), px(18), px(28)); setBackgroundColor(BG) }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(tv("‹", 30f, ACCENT, true).apply { setPadding(0, 0, px(14), px(4)); setOnClickListener { finish() } })
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tcol.addView(tv("기능 설명서", 24f, TEXT, true))
        tcol.addView(tv("AI 이어폰 · $VERSION", 13f, SUB))
        top.addView(tcol)
        col.addView(top)

        col.addView(EarphoneDiagram(this).apply { background = round(CARD, 18) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(250)).apply { topMargin = px(16) })

        for (sec in SECTIONS) {
            col.addView(tv(sec.title, 18f, TEXT, true).apply { setPadding(px(4), px(24), 0, px(8)) })
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(CARD, 16); setPadding(px(16), px(6), px(16), px(6)) }
            sec.items.forEachIndexed { i, it ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(10), 0, px(10)) }
                if (it.num != null) row.addView(TextView(this).apply {
                    text = it.num; textSize = 13f; setTextColor(BG); gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD)
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ACCENT) }
                }, LinearLayout.LayoutParams(px(24), px(24)).apply { marginEnd = px(12); topMargin = px(1) })
                else row.addView(View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ACCENT) } },
                    LinearLayout.LayoutParams(px(7), px(7)).apply { marginEnd = px(12); topMargin = px(9); marginStart = px(4) })
                val c = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                c.addView(tv(it.title, 16f, TEXT, true))
                if (it.desc.isNotEmpty()) c.addView(tv(it.desc, 14.5f, SUB).apply { setPadding(0, px(2), 0, 0) })
                row.addView(c, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                card.addView(row)
                if (i < sec.items.size - 1) card.addView(View(this).apply { setBackgroundColor(LINE) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1)))
            }
            col.addView(card)
        }
        col.addView(tv("닫기", 16f, BG, true).apply {
            gravity = Gravity.CENTER; background = round(ACCENT, 14); setPadding(0, px(14), 0, px(14)); setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(24) })
        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(col) })
    }
}

/** 목걸이형 오픈 이어폰 옆모습 + 부품 번호 */
class EarphoneDiagram(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val BODY = Color.parseColor("#3A404C"); private val EDGE = Color.parseColor("#C9D1DC")
    private val ACCENT = MainActivity.ACCENT; private val AMBER = Color.parseColor("#FF9F43")
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val lead = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5C6575"); strokeWidth = 1.5f * d }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MainActivity.BG; textSize = 12 * d; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MainActivity.TEXT; textSize = 12 * d; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        // 목 뒤 띠 (뒤쪽 큰 고리)
        stroke.color = BODY; stroke.strokeWidth = 12 * d
        val band = Path().apply { moveTo(w * 0.70f, h * 0.48f); cubicTo(w * 0.55f, h * 0.95f, w * 0.12f, h * 0.90f, w * 0.10f, h * 0.55f) }
        c.drawPath(band, stroke)
        // 귀걸이 고리
        stroke.strokeWidth = 8 * d
        c.drawPath(Path().apply { moveTo(w * 0.66f, h * 0.40f); quadTo(w * 0.70f, h * 0.12f, w * 0.80f, h * 0.22f) }, stroke)
        // 본체(오른쪽 귀 앞)
        fill.color = BODY
        val body = RectF(w * 0.66f, h * 0.36f, w * 0.90f, h * 0.56f)
        c.drawRoundRect(body, 26 * d, 26 * d, fill)
        stroke.color = EDGE; stroke.strokeWidth = 1.5f * d; c.drawRoundRect(body, 26 * d, 26 * d, stroke)
        // 스피커(원형)
        val spk = PointF(w * 0.76f, h * 0.46f)
        stroke.color = EDGE; stroke.strokeWidth = 2.5f * d; c.drawCircle(spk.x, spk.y, 12 * d, stroke)
        // 카메라 + 촬영 표시등
        val cam = PointF(w * 0.87f, h * 0.44f); val led = PointF(w * 0.87f, h * 0.52f)
        fill.color = Color.parseColor("#0B0D10"); c.drawCircle(cam.x, cam.y, 7 * d, fill)
        fill.color = ACCENT; c.drawCircle(cam.x, cam.y, 3 * d, fill)
        fill.color = AMBER; c.drawCircle(led.x, led.y, 2.5f * d, fill)
        // 오른쪽 버튼 + 충전 단자 (본체 아래)
        val btn = PointF(w * 0.70f, h * 0.58f); val port = PointF(w * 0.64f, h * 0.62f)
        fill.color = AMBER; c.drawRoundRect(RectF(btn.x - 7 * d, btn.y - 3 * d, btn.x + 7 * d, btn.y + 3 * d), 3 * d, 3 * d, fill)
        fill.color = EDGE; c.drawRoundRect(RectF(port.x - 6 * d, port.y - 2 * d, port.x + 6 * d, port.y + 2 * d), 2 * d, 2 * d, fill)
        // 터치 영역 + 마이크 (목 뒤 띠)
        val touch = PointF(w * 0.30f, h * 0.84f); val mic = PointF(w * 0.42f, h * 0.84f)
        fill.color = ACCENT; c.drawRoundRect(RectF(touch.x - 22 * d, touch.y - 3 * d, touch.x + 22 * d, touch.y + 3 * d), 3 * d, 3 * d, fill)
        fill.color = EDGE; c.drawCircle(mic.x, mic.y, 2.5f * d, fill)

        badge(c, cam, h * 0.12f, "1", "카메라")
        badge(c, btn, h * 0.80f, "2", "버튼")
        badge(c, led, h * 0.70f, "3", "표시등", dx = 26 * d)
        badge(c, touch, h * 0.55f, "4", "터치")
        badge(c, mic, h * 0.62f, "5", "마이크", dx = 6 * d)
        badge(c, spk, h * 0.12f, "6", "스피커", dx = -40 * d)
        badge(c, port, h * 0.30f, "7", "충전", dx = -70 * d)
    }

    private fun badge(c: Canvas, p: PointF, by: Float, n: String, t: String, dx: Float = 0f) {
        val r = 11 * d; val bx = p.x + dx
        c.drawLine(p.x, p.y, bx, by, lead)
        fill.color = ACCENT; c.drawCircle(bx, by, r, fill)
        c.drawText(n, bx, by + 4.3f * d, num)
        c.drawText(t, bx, if (by < p.y) by - r - 5 * d else by + r + 15 * d, label)
    }
}
