package com.siwhan.glasses

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.os.Bundle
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

    companion object {
        const val VERSION = "v0.16 (2026-12-19)"

        /** 제목 to 내용. 내용 줄 앞의 "• "는 목록. */
        val SECTIONS = listOf(
            "그림 번호" to listOf(
                "① 카메라 — 안경 앞 모서리. 사진은 320×180 크기",
                "② 터치 영역 — 음악·통화 제어, AI 답변 중단 (손가락 3개로)",
                "③ 앞쪽 버튼 — 사진 / 볼륨+ / 전원",
                "④ 뒤쪽 버튼 — AI에게 말 걸기(마이크 켜기·끄기) / 볼륨-",
                "⑤ 충전 단자 (USB-C)",
                "⑥ 스피커 — AI 답변이 여기서 나와요",
                "⑦ LED 표시등",
            ),
            "처음 한 번 준비" to listOf(
                "• Genimiro 앱은 '설정 → 애플리케이션 → Genimiro → 강제 중지' (두 앱이 같이 켜져 있으면 결과가 섞여요)",
                "• 앱을 켜면 안경에 자동으로 연결돼요. 홈 맨 위 카드가 'M89S 연결됨'(초록 점)이면 준비 끝",
                "• 연결이 안 되면 그 카드를 누르거나, 설정 › 더 보기 › 안경 연결 (초록 = 연결됨, 회색 = 연결 중, 주황 = 연결 안 됨)",
                "• 설정 › AI 연결에서 Gemini API 키를 붙여넣고 [저장] → [연결 테스트] → 바로 아래에 초록색 '✅ 연결 성공' 또는 주황색 '❌ 연결 실패 · 이유'가 나와요",
            ),
            "안경 버튼으로 쓰기" to listOf(
                "• 뒤쪽 버튼 1번 → 삑 소리 후 말하기 → 말을 멈추고 1.2초 지나면 자동으로 끝나고 AI가 안경 스피커로 대답 (뒤쪽 버튼을 한 번 더 눌러 직접 끝내도 돼요)",
                "• 5초 안에 아무 말도 안 하면 자동 취소, 한 번에 최대 30초",
                "• 말로 '내 앞에 뭐가 있어?', '이 글자 읽어 줘'처럼 물으면 AI가 알아서 사진을 찍어 보고 대답 (약 6~8초)",
                "• 앞쪽 버튼 1번 → 안경에 사진 저장 + ('앞쪽 버튼 = 사진 설명'이 켜져 있으면) AI가 지금 보이는 장면을 설명",
                "• 앞쪽 버튼 2번 → 볼륨 올리기 / 뒤쪽 버튼 2번 → 볼륨 내리기",
                "• 앞쪽 버튼 3초 → 전원 켜기·끄기",
                "• 앞 질문의 답을 기다리는 동안 한 말은 질문하지 않아요 (▶ 마지막 음성으로 들어 볼 수 있어요)",
            ),
            "앱 화면 (아래 탭 4개)" to listOf(
                "• 홈 — 연결 상태, 방금 한 질문과 답변·사진, [다시 듣기], 큰 버튼 [보이는 것 설명] [다시 질문]",
                "• 홈 카드 맨 위 글자가 지금 단계를 알려 줘요: 듣고 있어요 → 알아듣는 중 → 생각하는 중 → 말하는 중",
                "• 대화 기록 — 지금까지 질문과 답변(최근 100개). 누르면 답을 다시 들려줘요",
                "• 보관함 — 사진·동영상·녹음을 골라 메인서버에 올리기",
                "• 설정 — 답변 음량, 질문하는 방식, AI 연결, 기능 설명서, 개발자 화면",
                "• 설정 › 개발자 화면 — 로그, 버튼 신호, 배터리, 초기화, 녹음 듣기·공유 (문제가 생기면 [로그 복사]해서 보내 주세요)",
                "• 오른쪽 위 ? — 이 설명서",
            ),
            "☁️ 서버 보관함 (수동 올리기)" to listOf(
                "• 위쪽 [☁️ 서버] → 메인서버 계정(다른 앱과 같은 이메일)으로 로그인",
                "• 이 앱이 받은 AI 사진·녹음은 목록에서 눌러서 선택 (☑)",
                "• [🖼 폰 갤러리에서 고르기] 폰에 있는 사진·동영상 선택 — 안경으로 찍은 고화질 사진·동영상은 Genimiro 앨범에서 폰에 내려받은 뒤 여기서 고르면 돼요",
                "• [⬆ 고른 것 올리기] 고른 것만 올라가요. 자동으로 올라가는 건 없어요",
                "• 파일당 50MB까지. 올린 파일은 '✅ 올림'으로 표시",
                "• 보관 위치: 메인서버(woowatato-main) › glasses 보관함 › 내 계정 › 날짜 폴더",
            ),
            "동영상" to listOf(
                "• 지금: 안경 뒤쪽 버튼 길게 = 동영상 촬영 시작, 촬영 중 뒤쪽 버튼 1번 = 끝 (안경에 저장)",
                "• 앱에서 녹화 시작·끝 버튼과 영상 가져오기는 통신 분석 중 (다음 버전)",
            ),
            "설정" to listOf(
                "• 답변 음량 — [−] [+] 또는 막대 (10%씩). 답을 읽기 전에 폰 미디어 음량을 이 값으로 맞춰요 (기본 100%)",
                "• 말 멈추면 자동으로 끝내기 — 1.2초 조용하면 질문 완료 (끄면 뒤쪽 버튼을 다시 눌러야 끝나요)",
                "• 말 끝나면 바로 질문 — 끄면 홈의 [다시 질문]을 눌러야 보내요",
                "• 앞쪽 버튼 = 장면 설명 — 끄면 앞쪽 버튼은 사진 저장만 (볼륨 2번 누를 때는 꺼 두기)",
                "• 모든 질문에 사진 붙이기 — 끄면 AI가 필요할 때만 찍어요 (추천)",
            ),
            "알아 둘 점" to listOf(
                "• 인터넷이 필요해요. 잠깐 끊겨도 2번까지 자동으로 다시 시도해요. 인터넷이 없으면(비행기 안 등) '인터넷 연결이 없어요'라고 알려 줘요",
                "• Gemini 유료 등급(Tier 1) 키라서 쓴 만큼 요금이 나가요. 가장 저렴한 Flash-Lite 모델 사용",
                "• 안경 버튼으로 찍은 사진은 안경 안에 저장돼요. 폰으로 옮기려면 Genimiro의 앨범 동기화",
                "• 사진 질문은 사진 찍기 약 3초 + AI 약 2초가 걸려요",
            ),
            "버전 기록" to listOf(
                "v0.1 연결·서비스 목록 / v0.2 등록된 안경 바로 연결 / v0.3 앞·뒤 버튼, AI 사진",
                "v0.4~0.6 음성 저장·복원 / v0.7 Gemini 연동, 답변 읽기",
                "v0.8 AI가 사진 필요 판단, 지어낸 장면 방지, 인터넷 재시도",
                "v0.9 답변 음량, 녹음 증폭, 앞쪽 버튼·앱 버튼 사진 설명",
                "v0.10 기능 설명서(안경 그림) 추가",
                "v0.11 서버 보관함(메인서버 glasses) 수동 올리기",
                "v0.12 체크 글자 안 보이던 문제 수정, 음량 [−][+] 버튼과 % 표시, 버튼 모양 정리",
                "v0.13 말 끝 자동 감지(1.2초), 질문이 여러 개로 쪼개지던 문제 수정, 못 알아들은 말은 질문 안 함, 인터넷 없음 안내",
                "v0.14 화면 전면 개편: 홈·대화 기록·보관함·설정 탭, 자동 연결, 단계 표시, 개발자 화면 분리, 앱 이름 'AI 안경'",
                "v0.15 연결 테스트 결과를 설정 화면에 바로 표시 (성공·실패 이유)",
                "v0.16 설정의 안경 연결 줄에 연결 상태 표시 (초록·회색·주황)",
            ),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.parseColor("#3B2A8C")
        val dp = resources.displayMetrics.density
        fun px(v: Int) = (v * dp).toInt()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(px(16), px(16), px(16), px(24))
            setBackgroundColor(Color.parseColor("#F4F2FB"))
        }
        col.addView(TextView(this).apply {
            text = "📖 AI 안경 기능 설명서"; textSize = 22f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2A1F7A"))
        })
        col.addView(TextView(this).apply { text = "M89S AI 스마트 안경 · $VERSION"; textSize = 13f; setTextColor(Color.GRAY) })
        col.addView(GlassesDiagram(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(230)).apply { topMargin = px(10) })
        for ((title, lines) in SECTIONS) {
            col.addView(TextView(this).apply {
                text = title; textSize = 17f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#5B4BD6")); setPadding(px(10), px(4), px(10), px(4))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(14) })
            for (l in lines) col.addView(TextView(this).apply {
                text = l; textSize = 15f; setTextColor(Color.parseColor("#1F2430")); setLineSpacing(0f, 1.15f)
                setPadding(px(4), px(5), px(4), 0)
            })
        }
        col.addView(TextView(this).apply {
            text = "닫기"; textSize = 16f; setTextColor(Color.WHITE); gravity = android.view.Gravity.CENTER
            setBackgroundColor(Color.parseColor("#3B2A8C")); setPadding(0, px(12), 0, px(12))
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(20) })
        setContentView(ScrollView(this).apply { addView(col) })
    }
}

/** 안경을 옆에서 본 그림 + 부품 번호 (제품 설명서 그림을 단순화) */
class GlassesDiagram(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5 * d; color = Color.parseColor("#2A1F7A"); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val lens = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D9E6F5") }
    private val part = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E0A100") }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.5f * d; color = Color.parseColor("#C0392B") }
    private val badge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#C0392B") }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 12 * d; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#333333"); textSize = 11.5f * d }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(Color.WHITE)
        // 앞 테(렌즈) — 왼쪽, 비스듬히
        val lensRect = RectF(w * 0.04f, h * 0.30f, w * 0.30f, h * 0.78f)
        c.drawOval(lensRect, lens); c.drawOval(lensRect, frame)
        // 안경다리 — 앞 테 위쪽에서 오른쪽으로, 끝에서 아래로 휨
        val y = h * 0.36f
        val temple = Path().apply {
            moveTo(w * 0.27f, y); lineTo(w * 0.80f, y)
            quadTo(w * 0.92f, y, w * 0.96f, h * 0.62f)
        }
        frame.strokeWidth = 9 * d; c.drawPath(temple, frame); frame.strokeWidth = 5 * d
        // 부품 위치
        val cam = PointF(w * 0.29f, y)
        val touch = PointF(w * 0.40f, y)
        val front = PointF(w * 0.50f, y + 1 * d)
        val rear = PointF(w * 0.57f, y + 1 * d)
        val port = PointF(w * 0.66f, y + 1 * d)
        val spk = PointF(w * 0.80f, y + 2 * d)
        val led = PointF(w * 0.06f, h * 0.36f)
        c.drawCircle(cam.x, cam.y, 6 * d, part)
        c.drawRect(touch.x - 18 * d, y - 3 * d, touch.x + 18 * d, y + 3 * d, Paint(part).apply { alpha = 120 })
        c.drawRoundRect(front.x - 6 * d, y - 2 * d, front.x + 6 * d, y + 4 * d, 3 * d, 3 * d, part)
        c.drawRoundRect(rear.x - 6 * d, y - 2 * d, rear.x + 6 * d, y + 4 * d, 3 * d, 3 * d, part)
        c.drawRoundRect(port.x - 8 * d, y - 2 * d, port.x + 8 * d, y + 3 * d, 3 * d, 3 * d, Paint(part).apply { color = Color.DKGRAY })
        for (i in 0..2) c.drawLine(spk.x - 8 * d + i * 7 * d, y - 3 * d, spk.x - 8 * d + i * 7 * d, y + 3 * d, Paint(line).apply { color = Color.DKGRAY })
        c.drawCircle(led.x, led.y, 4 * d, Paint(part).apply { color = Color.parseColor("#2ECC71") })
        // 번호 표시 (위쪽 3개, 아래쪽 4개)
        tag(c, cam, w * 0.26f, h * 0.12f, "①", "카메라")
        tag(c, touch, w * 0.42f, h * 0.12f, "②", "터치")
        tag(c, spk, w * 0.78f, h * 0.12f, "⑥", "스피커")
        tag(c, front, w * 0.42f, h * 0.80f, "③", "앞쪽")
        tag(c, rear, w * 0.58f, h * 0.80f, "④", "뒤쪽")
        tag(c, port, w * 0.74f, h * 0.80f, "⑤", "충전")
        tag(c, led, w * 0.10f, h * 0.12f, "⑦", "LED")
    }

    private fun tag(c: Canvas, p: PointF, tx: Float, ty: Float, n: String, t: String) {
        c.drawLine(p.x, p.y, tx, ty, line)
        val r = 11 * d
        c.drawCircle(tx, ty, r, badge)
        c.drawText(n.let { when (it) { "①" -> "1"; "②" -> "2"; "③" -> "3"; "④" -> "4"; "⑤" -> "5"; "⑥" -> "6"; else -> "7" } }, tx, ty + 4 * d, num)
        val below = ty > height / 2
        c.drawText(t, tx - label.measureText(t) / 2, if (below) ty + r + 13 * d else ty - r - 4 * d, label)
    }
}
