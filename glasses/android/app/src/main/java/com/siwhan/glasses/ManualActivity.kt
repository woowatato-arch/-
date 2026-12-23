package com.siwhan.glasses

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 기능 설명서 화면.
 * ※ 앱 기능을 바꾸면 이 파일의 SECTIONS 와 VERSION 도 반드시 함께 고친다. (사용자 요청, 2026-12-19)
 */
class ManualActivity : Activity() {

    /** 항목: 제목 + 설명 (설명은 비워도 됨) */
    class Item(val title: String, val desc: String = "", val num: String? = null)
    class Section(val title: String, val items: List<Item>)

    companion object {
        const val VERSION = "v0.20 (2026-12-24)"

        val SECTIONS = listOf(
            Section("그림 번호", listOf(
                Item("카메라", "안경 앞 모서리. AI용 사진은 320×180 크기", "1"),
                Item("터치 영역", "음악·전화 받기/끊기, AI 답변 중단 (손가락 3개로)", "2"),
                Item("앞쪽 버튼", "1번: 사진 + 설정한 동작 · 2번: 볼륨+ · 3초: 전원", "3"),
                Item("뒤쪽 버튼", "1번: AI에게 말 걸기 · 2번: 볼륨- · 길게: 동영상", "4"),
                Item("충전 단자", "USB-C", "5"),
                Item("스피커", "AI 답변과 통역이 여기서 나와요", "6"),
                Item("LED 표시등", "", "7"),
            )),
            Section("처음 한 번 준비", listOf(
                Item("Genimiro 앱 강제 중지", "설정 → 애플리케이션 → Genimiro → 강제 중지. 두 앱이 같이 켜져 있으면 결과가 섞여요"),
                Item("앱 켜기", "안경에 자동으로 연결돼요. 홈 맨 위 카드가 초록 점이면 준비 끝"),
                Item("AI 연결", "설정 › AI 연결에 Gemini API 키를 붙여넣고 [저장] → [연결 테스트] → 바로 아래 초록색 '연결 성공'"),
            )),
            Section("AI에게 묻기", listOf(
                Item("말로 묻기", "뒤쪽 버튼 → 말하기 → 말을 멈추면 자동으로 끝나고 안경 스피커로 대답"),
                Item("보이는 것 묻기", "\"내 앞에 뭐가 있어?\"처럼 물으면 AI가 알아서 사진을 찍어 보고 대답"),
                Item("지금 정보 묻기", "\"오늘 날씨 어때?\" · \"오늘 뉴스\"처럼 물으면 구글 검색으로 찾아서 대답 (오늘 날짜·시각도 알고 있어요)"),
                Item("여기가 어디야", "휴대폰의 대략 위치로 도시·동 이름을 알려줘요. 설정 › 위치 쓰기를 켜고 위치 권한 허용 (좌표는 보내지 않아요)"),
                Item("말로 찍기", "\"사진 찍어\" = 안경에 사진 저장 · \"동영상 찍어\" / \"그만 찍어\" = 동영상 (동영상 명령은 시험 중)"),
                Item("다시 질문", "홈의 [다시 질문] — 마지막 녹음을 다시 보내요"),
                Item("다시 듣기", "홈의 [다시 듣기] 또는 대화 기록에서 항목을 누르기"),
            )),
            Section("보이는 것 · 글자 번역", listOf(
                Item("보이는 것 설명", "홈 [보이는 것 설명] 또는 앞쪽 버튼 (앞쪽 버튼 동작이 '장면 설명'일 때)"),
                Item("보이는 글 번역", "홈 [보이는 글 번역] 또는 앞쪽 버튼 (동작이 '글자 번역'일 때). 간판·메뉴판의 글자를 읽고 한국어로 알려줘요"),
                Item("잘 읽으려면", "사진이 작아서(320×180) 글자에 20~50cm까지 가까이 가서 정면으로 보세요"),
                Item("카메라 보기", "홈 [카메라 보기] — 3초마다 안경 카메라 화면을 보여줘서 방향을 맞출 수 있어요. 1분 뒤 저절로 꺼져요"),
            )),
            Section("실시간 통역", listOf(
                Item("켜기", "홈 [통역 모드] → 화면이 '통역 중'으로 바뀌어요"),
                Item("말하기", "통역 모드를 켠 뒤 꼭 안경 뒤쪽 버튼을 1번 눌러야 듣기 시작해요 → 말하기. 말이 끝나거나 10초마다 끊어서 계속 번역하고, 말소리가 없는 부분은 보내지 않아요"),
                Item("텔레비전·영화", "설정 › 통역할 소리를 듣는 곳 › '휴대폰 마이크' — 안경 버튼 없이 휴대폰이 듣고 계속 통역해요"),
                Item("빠르기", "앞 문장을 번역하는 동안에도 다음 문장을 같이 보내요 (최대 3개). 결과는 말한 순서대로 나와요"),
                Item("방향", "한국어로 말하면 설정한 언어로, 다른 언어가 들리면 한국어로 번역"),
                Item("상대에게 보여주기", "번역된 글이 홈 화면에 크게 나와요. 폰 화면을 상대에게 보여 주세요"),
                Item("끝내기", "뒤쪽 버튼 1번 더, 또는 홈 [통역 모드]를 다시 눌러 끄기"),
                Item("언어 바꾸기", "설정 › 통역 언어 (영어·중국어·일본어 등)"),
            )),
            Section("전화 받기", listOf(
                Item("받기", "전화가 오면 터치 영역을 1번 톡 — 안경으로 통화해요"),
                Item("끊기", "통화 중 터치 영역 1번"),
                Item("거절", "전화가 올 때 터치 영역 2번"),
                Item("건 사람 이름", "설정 › 전화 건 사람 이름 읽어 주기를 켜면 \"○○ 님 전화예요\"라고 말해요 (연락처·전화 권한 필요)"),
                Item("참고", "전화는 폰과 안경이 직접 처리해요 (이 앱이 꺼져 있어도 돼요)"),
            )),
            Section("소리가 작을 때", listOf(
                Item("답변 음량", "설정 › 답변 음량 100%"),
                Item("소리 키우기", "설정 › 소리 키우기 — 답변 소리 자체를 최대 +15dB까지 키워요 (기본 +10dB)"),
                Item("안경 볼륨", "안경 앞쪽 버튼을 빠르게 2번씩 여러 번 (볼륨+). 이때는 앞쪽 버튼 동작을 '사진 저장만'으로 잠깐 바꿔 두세요"),
                Item("폰 설정", "설정 → 연결 → 블루투스 → 오른쪽 위 ⋮ → 고급 설정 → '미디어 볼륨 동기화'를 켜면 폰 음량과 안경 음량이 함께 움직여요"),
            )),
            Section("빠르게 대답받기", listOf(
                Item("말 끝 기다림", "설정 › 말 끝 기다림 — 짧을수록 빨리 대답 (기본 0.9초)"),
                Item("말하기 속도", "설정 › 말하기 속도 — 답변을 읽는 속도"),
                Item("사진 질문", "사진을 찍는 데 약 2~3초가 더 걸려요. 사진이 필요 없는 질문은 1.5~2초"),
            )),
            Section("아래 탭", listOf(
                Item("홈", "안경 사진 카드(연결 상태·배터리, 누르면 다시 연결), 질문과 답변, 큰 버튼 6개"),
                Item("대화 기록", "최근 100개. 누르면 다시 들려줘요"),
                Item("보관함", "안경 보관함(제조사 앱으로 받은 사진·동영상을 날짜별로 모으기)과 서버 올리기. 자동 업로드 없음, 파일당 50MB"),
                Item("설정", "소리, 질문 방식, 통역 언어, AI 연결, 개발자 화면"),
            )),
            Section("알아 둘 점", listOf(
                Item("인터넷", "필요해요. 끊겨 있으면 8초까지 기다렸다가 보내고, 키·사용 한도 문제는 이유를 바로 말해 줘요"),
                Item("화면 꺼짐", "안경이 연결되면 알림줄에 'AI 안경' 알림이 떠요. 이 알림이 있는 동안은 화면을 꺼도 대답해요"),
                Item("자동 다시 연결", "쓰다가 끊기면(전원·거리) 안경이 다시 보이는 대로 저절로 붙어요"),
                Item("요금", "Gemini 유료 등급(Tier 1) 키라서 쓴 만큼 요금이 나가요. 가장 저렴한 Flash-Lite 사용"),
                Item("동영상", "뒤쪽 버튼 길게 = 촬영(안경에 저장). 안경에서 휴대폰으로 받은 영상은 안경 보관함에서 볼 수 있어요"),
                Item("문제가 생기면", "설정 › 개발자 화면 › [로그 복사] 해서 보내 주세요 (API 키는 들어 있지 않아요)"),
            )),
            Section("버전 기록", listOf(
                Item("v0.1~0.6", "연결, 버튼, AI 사진, 음성 저장·복원"),
                Item("v0.7~0.9", "Gemini 연동, AI가 사진 필요 판단, 음량, 사진 설명"),
                Item("v0.10~0.13", "설명서, 서버 보관함, 말 끝 자동 감지"),
                Item("v0.14~0.16", "화면 전면 개편, 연결 테스트·연결 상태 표시"),
                Item("v0.17", "실시간 통역, 보이는 글 번역, 소리 키우기·말하기 속도, 말 끝 기다림 0.9초, 설명서·그림 새로 그림"),
                Item("v0.18", "배터리 100%가 ':0%'로 보이던 문제 수정, 통역 모드에서 뒤쪽 버튼 안내"),
                Item("v0.20", "새 아이콘(안경 사진), 화면 색을 사진에 맞춰 하늘색·검정·파랑으로 새로 디자인, 홈 맨 위에 안경 사진 카드"),
                Item("v0.19", "카메라이어폰 앱 장점 옮김: 계속 통역·휴대폰 마이크 통역·동시 3개, 검색·날짜·위치 답변, 말로 찍기, 카메라 보기, 안경 보관함, 자동 다시 연결, 화면 꺼도 동작, 전화 건 사람 이름"),
            )),
        )
    }

    private val P = Color.parseColor("#1F7AE0")
    private val PD = Color.parseColor("#0B2A4A")
    private val BG = Color.parseColor("#F4F8FC")
    private val LINE = Color.parseColor("#E3ECF5")
    private val TEXT = Color.parseColor("#0E1116")
    private val SUB = Color.parseColor("#5B6B7C")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        if (Build.VERSION.SDK_INT >= 23) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val d = resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        fun round(c: Int, r: Int, stroke: Int? = null) = GradientDrawable().apply { setColor(c); cornerRadius = px(r).toFloat(); if (stroke != null) setStroke(px(1), stroke) }
        fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD); setLineSpacing(0f, 1.25f)
        }

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(18), px(12), px(18), px(28)); setBackgroundColor(BG) }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(tv("‹", 30f, P, true).apply { setPadding(0, 0, px(14), px(4)); setOnClickListener { finish() } })
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tcol.addView(tv("기능 설명서", 24f, PD, true))
        tcol.addView(tv("M89S AI 스마트 안경 · $VERSION", 13f, SUB))
        top.addView(tcol)
        col.addView(top)

        // v0.20: 맨 위에 새 아이콘의 안경 사진
        col.addView(android.widget.ImageView(this).apply { setImageResource(R.drawable.hero_glasses); scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            background = round(Color.parseColor("#DDEEFB"), 20); clipToOutline = true },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(170)).apply { topMargin = px(16) })
        col.addView(GlassesDiagram(this).apply { background = round(Color.WHITE, 18, LINE) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(230)).apply { topMargin = px(16) })

        for (sec in SECTIONS) {
            col.addView(tv(sec.title, 18f, PD, true).apply { setPadding(px(4), px(24), 0, px(8)) })
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(Color.WHITE, 16, LINE); setPadding(px(16), px(6), px(16), px(6)) }
            sec.items.forEachIndexed { i, it ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(10), 0, px(10)) }
                if (it.num != null) row.addView(TextView(this).apply {
                    text = it.num; textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD)
                    background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(P) }
                }, LinearLayout.LayoutParams(px(24), px(24)).apply { marginEnd = px(12); topMargin = px(1) })
                else row.addView(View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(P) } },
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
        col.addView(tv("닫기", 16f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; background = round(P, 14); setPadding(0, px(14), 0, px(14)); setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(24) })
        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(col) })
    }
}

/** 안경 옆모습 + 부품 번호. 번호에서 부품까지는 곧은 세로선 */
class GlassesDiagram(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val PD = Color.parseColor("#0B2A4A"); private val P = Color.parseColor("#1F7AE0")
    private val AMBER = Color.parseColor("#EF9F27")
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val lead = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9CC8F2"); strokeWidth = 1.5f * d }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 12 * d; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PD; textSize = 12 * d; typeface = Typeface.DEFAULT_BOLD }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val y = h * 0.44f
        val lens = RectF(w * 0.05f, h * 0.30f, w * 0.25f, h * 0.72f)
        fill.color = Color.parseColor("#E6F1FB"); c.drawRoundRect(lens, 34 * d, 34 * d, fill)
        stroke.color = PD; stroke.strokeWidth = 5 * d; c.drawRoundRect(lens, 34 * d, 34 * d, stroke)
        fill.color = PD; c.drawRoundRect(RectF(w * 0.23f, y - 6 * d, w * 0.84f, y + 6 * d), 6 * d, 6 * d, fill)
        stroke.strokeWidth = 12 * d
        c.drawPath(Path().apply { moveTo(w * 0.83f, y); quadTo(w * 0.93f, y, w * 0.96f, h * 0.70f) }, stroke)
        val led = PointF(w * 0.09f, h * 0.33f); val cam = PointF(w * 0.27f, y); val touch = PointF(w * 0.41f, y)
        val front = PointF(w * 0.52f, y); val rear = PointF(w * 0.59f, y); val port = PointF(w * 0.68f, y); val spk = PointF(w * 0.80f, y)
        fill.color = Color.parseColor("#1D9E75"); c.drawCircle(led.x, led.y, 5 * d, fill)
        fill.color = Color.parseColor("#111111"); c.drawCircle(cam.x, cam.y, 7 * d, fill)
        stroke.color = AMBER; stroke.strokeWidth = 2 * d; c.drawCircle(cam.x, cam.y, 7 * d, stroke)
        fill.color = Color.parseColor("#1F7AE0"); c.drawRoundRect(RectF(touch.x - 20 * d, y - 4 * d, touch.x + 20 * d, y + 4 * d), 4 * d, 4 * d, fill)
        fill.color = AMBER
        for (p in listOf(front, rear)) c.drawRoundRect(RectF(p.x - 6 * d, y - 3 * d, p.x + 6 * d, y + 3 * d), 3 * d, 3 * d, fill)
        fill.color = Color.parseColor("#9CC8F2"); c.drawRoundRect(RectF(port.x - 8 * d, y - 2.5f * d, port.x + 8 * d, y + 2.5f * d), 2 * d, 2 * d, fill)
        fill.color = Color.parseColor("#CFE4F8"); for (i in 0..3) c.drawCircle(spk.x - 9 * d + i * 6 * d, y, 1.3f * d, fill)
        badge(c, led, h * 0.15f, "7", "LED", 0)
        badge(c, cam, h * 0.15f, "1", "카메라", 0)
        badge(c, touch, h * 0.15f, "2", "터치", 0)
        badge(c, spk, h * 0.15f, "6", "스피커", 0)
        badge(c, front, h * 0.66f, "3", "앞쪽", 1)
        badge(c, port, h * 0.66f, "5", "충전", 1)
        badge(c, rear, h * 0.87f, "4", "뒤쪽", 2)
    }

    /** where: 0 = 글자 위, 1 = 글자 아래, 2 = 글자 오른쪽 */
    private fun badge(c: Canvas, p: PointF, by: Float, n: String, t: String, where: Int) {
        val r = 11 * d
        c.drawLine(p.x, p.y, p.x, by, lead)
        fill.color = P; c.drawCircle(p.x, by, r, fill)
        c.drawText(n, p.x, by + 4.3f * d, num)
        val tw = label.measureText(t)
        when (where) {
            0 -> c.drawText(t, p.x - tw / 2, by - r - 5 * d, label)
            1 -> c.drawText(t, p.x - tw / 2, by + r + 15 * d, label)
            else -> c.drawText(t, p.x + r + 5 * d, by + 4.3f * d, label)
        }
    }
}
