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
        const val VERSION = "v1.4 (2026-12-24)"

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
                Item("휴대폰에 이어폰 등록", "설정 → 연결 → 블루투스에서 이어폰(Glasses_…)을 연결해 두세요. 음악·통화·터치 호출에 필요해요"),
                Item("GlassX 앱 강제 중지", "설정 → 애플리케이션 → GlassX → 강제 중지. 두 앱이 같이 켜져 있으면 이어폰을 서로 차지해요"),
                Item("앱 켜기", "이어폰의 BLE 기기(E12-…)를 찾아 자동으로 연결해요. 홈 맨 위 카드가 초록 점이면 준비 끝. 다음부터는 바로 연결"),
                Item("AI 연결", "설정 › AI 연결에 Gemini API 키를 붙여넣고 [저장] → [연결 테스트]"),
            )),
            Section("AI에게 묻기", listOf(
                Item("\"Hi Luma\"", "\"Hi Luma\" 하고 이어서 질문 → 말을 멈추면 자동으로 끝나고 이어폰으로 대답해요. 이어폰이 직접 알아들어요"),
                Item("보이는 것 묻기", "\"내 앞에 뭐가 있어?\"처럼 물으면 AI가 알아서 이어폰 카메라로 사진(320×180)을 찍어 보고 대답"),
                Item("3탭으로 부르기", "터치 영역을 3번 톡톡(이전 곡) → 1초쯤 뒤 '지금 말하세요'가 뜨면 말하기 → 통화 마이크로 듣고 대답해요. 다른 앱에서 음악이 나오는 동안은 그 앱의 '이전 곡'이 돼요 (설정 › '3탭으로 AI 부르기'로 끄기)"),
                Item("여기가 어디야?", "위치를 묻는 질문은 휴대폰 위치의 도시 이름(정확한 좌표 말고)을 함께 보내 답해요. 사진이 필요하면 이어폰 사진도 함께 봐요 (위치 권한 필요)"),
                Item("실시간 정보", "날씨·뉴스·가격처럼 지금 정보는 제미나이가 구글 검색으로 찾아 답해요. 설정 › AI 연결 › 실시간 검색 모델: Lite(기본, 1.5~3초) / Flash(7~8초, 답이 일정함). 지역을 말하지 않으면 폰 위치의 도시 기준 (정확한 좌표는 보내지 않고 도시 이름만)"),
                Item("인터넷이 끊기면", "연결될 때까지 최대 10초 기다렸다가 1번 다시 보내요. 그래도 안 되면 홈에 이유를 보여 줘요"),
                Item("다시 질문 · 다시 듣기", "홈의 [다시 질문]은 마지막 녹음을 다시 보내요. 대화 기록에서 항목을 누르면 다시 들려줘요"),
            )),
            Section("말로 사진·동영상 찍기", listOf(
                Item("사진", "\"Hi Luma, 사진 찍어\" → 이어폰에 사진을 저장하고 \"사진을 찍었어요\"라고 알려 줘요"),
                Item("동영상", "\"Hi Luma, 동영상 찍어\" → 설정 › 사진·동영상 찍기 › 동영상 촬영 시간(10초·30초·1분·3분, 기본 30초)만큼 찍고 자동으로 멈춰요. \"1분 동영상 찍어\"처럼 말하면 그 시간으로"),
                Item("멈추기", "\"Hi Luma, 그만 찍어\" → 바로 멈춰요"),
                Item("대화 기록", "찍을 때마다 대화 기록에 '이어폰에 저장했어요' 카드가 남아요. 사진·동영상은 이어폰 메모리에 있어서 보관함에서 가져와야 보여요"),
            )),
            Section("버튼 1번(사진) · 보이는 것", listOf(
                Item("버튼 1번", "사진을 이어폰에 저장한 뒤, 설정한 동작(장면 설명 / 글자 번역)을 해요. '사진 저장만'으로 끌 수 있어요"),
                Item("보이는 것 설명 · 글 번역", "홈 버튼으로도 해요. 글자는 20~50cm까지 가까이"),
                Item("카메라 위치 조정", "홈 [카메라 위치 조정] → 이어폰 카메라 화면에 가운데 십자와 격자가 보여요. 보고 싶은 곳이 십자에 오도록 이어폰 각도를 맞추고 [다 맞췄어요]. 1분 뒤 자동으로 꺼져요"),
                Item("카메라 켜기 · 화면 확인", "홈 [카메라 켜기] → 약 3초마다 이어폰 카메라 화면이 크게 보여요. 방향을 맞추고 [글자 번역]·[장면 설명]을 누르면 보이는 그 사진을 AI에 보내요. 1분 뒤 자동으로 꺼져요(배터리 절약)"),
                Item("이어폰에 저장된 사진·영상", "보관함 › [이어폰 보관함 열기] › [이어폰에서 가져오기]로 이 앱에 받아요"),
            )),
            Section("실시간 통역", listOf(
                Item("켜기", "홈 [통역 모드]를 켜요"),
                Item("\"Hi Luma\" = 계속 통역", "한 번 부르면 통역 모드를 끌 때까지 이어폰 마이크로 들리는 말을 10초씩 끊어 계속 통역 (TV·주변 말도 섞일 수 있음)"),
                Item("통역 모델", "설정 › AI 연결 › 통역 모델: Flash(기본, 중국어를 정확히 알아들음, 말 끝난 뒤 약 3초) / Lite(빠르고 싸지만 받아쓰기가 자주 틀림)"),
                Item("3탭", "통역 모드에서는 3탭을 쓰지 않아요 (일반 모드에서만 AI 부르기)"),
                Item("방향", "한국어로 말하면 설정한 언어로, 다른 언어가 들리면 한국어로"),
                Item("끝내기", "홈 [통역 모드]를 다시 눌러 끄기"),
            )),
            Section("소리가 작을 때", listOf(
                Item("답변 음량 · 소리 키우기", "설정에서 조절. 그래도 작으면 이어폰 터치 영역을 앞으로 밀기(볼륨+)"),
            )),
            Section("이어폰 보관함", listOf(
                Item("무엇이 들어오나", "이어폰으로 찍어 이어폰 메모리에 저장된 사진·동영상만 (버튼 1번 사진, 버튼 2번 영상, 말로 찍은 것). 질문·검색용으로 찍은 작은 사진과 녹음은 들어오지 않아요"),
                Item("제조사 앱에서 받아 오기 (가장 쉬운 방법)", "[제조사 앱에서 받아 오기] → 제조사 앱이 열리면 스마트 › 앨범 › ✏ › 전체 선택 › [다운로드] → 이 앱으로 돌아오면 이어폰 사진·동영상만 자동으로 담겨요. 끝나면 제조사 앱을 꺼 두라고 물어봐요 (켜 두면 이어폰을 붙잡고 있어서 \"Hi Luma\"가 안 될 수 있음)"),
                Item("갤러리에서 가져오기 (지금 쓰는 방법)", "제조사 앱(GlassX) › 아래 '스마트' 탭 › 앨범 › [가져오기]로 휴대폰에 받은 뒤, 이 화면의 [갤러리에서 가져오기]를 누르면 이름이 DH-로 시작하는 이어폰 사진·동영상만 찾아 보관함에 담아요. 비밀번호가 필요 없어요. 처음엔 사진·동영상 권한을 허용해 주세요"),
                Item("이어폰에서 바로 가져오기: 비밀번호", "설정 › 사진·동영상 찍기 › [비밀번호 넣기]. 비밀번호는 아직 확인되지 않았어요 (휴대폰 저장 목록에도 없음). 알게 되면 넣고, 그 전에는 [갤러리에서 가져오기]를 써요. 이 휴대폰 안에만 저장돼요"),
                Item("가져오기", "[이어폰에서 가져오기] → 이어폰 와이파이를 켜고 잠깐 붙어서 새 사진·동영상만 받아요. 처음엔 와이파이 연결 허락 창이 떠요. 받는 동안 휴대폰 데이터 인터넷은 그대로예요. 제조사 앱은 꺼 두세요"),
                Item("이어폰에서 지우기", "받은 뒤 '이어폰에서 지울까요?'를 물어요. 처음 한 번은 1개만 지워 보고 정말 지워졌는지 확인한 뒤, 다음부터 전부 지워요"),
                Item("보기", "날짜별 사진첩. 누르면 크게 보기, 동영상은 재생"),
                Item("고르기", "길게 누르면 여러 개 고르기 → [지우기](이 앱 안의 복사본만, 확인 창 있음) / [올리기](메인서버)"),
            )),
            Section("보관함 · 서버", listOf(
                Item("올리기", "보관함 › [사진·동영상 올리기]에서 고른 파일만 메인서버 earphone 보관함에 올라가요 (자동 업로드 없음, 파일당 50MB)"),
            )),
            Section("알아 둘 점", listOf(
                Item("검색 비교", "설정 › 개발자 화면 › [검색앱 비교]: 같은 질문을 제미나이 Lite·Flash(구글 검색)에 동시에 보내 답 내용과 걸린 시간을 나란히 비교"),
                Item("개발자 화면", "설정 › 개발자 화면: 신호 로그, [1단계 진단 화면](신호 원본·주변 찾기·명령 보내기)"),
                Item("개인정보", "API 키는 폰 안에만 저장돼요. 로그에는 블루투스 신호만 남아요"),
            )),
            Section("버전 기록", listOf(
                Item("v1.4 (2026-12-24)", "디자인 새로: 앱 아이콘을 제품 사진으로, 얼음빛 하늘 배경 · 그래파이트 단추 · 렌즈 파랑 강조, 홈 첫 카드에 이어폰 사진과 배터리·음량·현재 위치"),
                Item("v1.3 (2026-12-21)", "이어폰 보관함에 [제조사 앱에서 받아 오기]: 제조사 앱을 열고, 다운로드 후 돌아오면 자동으로 담기 + 제조사 앱 끄기 안내. 보관함 동영상 길이를 반올림으로 표시"),
                Item("v1.2 (2026-12-21)", "이어폰 보관함에 [갤러리에서 가져오기]: 제조사 앱으로 받은 이어폰 사진·동영상(DH-…)만 찾아 담기 (와이파이 비밀번호를 몰라도 됨)"),
                Item("v1.1 (2026-12-21)", "앱 이름을 '카메라이어폰 AI'(앱 안 제목 '카메라이어폰 AI 비서앱')로 바꿈. 이어폰 보관함: 이어폰 와이파이로 사진·동영상 가져오기, 이어폰에서 지우기(허락 후), 사진첩 화면·크게 보기·재생·지우기·서버 올리기. 촬영하면 대화 기록에 카드. 서버 로그인 칸 글씨가 안 보이던 문제 수정"),
                Item("v0.7.6 (2026-12-21)", "질문에는 [저장]한 키만 써요 (입력칸을 고치다 만 글자가 섞이지 않게). 키 오류 때 보낸 키의 길이·끝자리를 기록"),
                Item("v1.0 (2026-12-21)", "\"Hi Luma\" 말로 사진 찍기·동영상 찍기(촬영 시간 설정, 말로 길이 지정, 그만 찍어)"),
                Item("v0.9.7 (2026-12-21)", "인터넷이 잠깐 끊긴 순간의 질문은 버리지 않고 최대 8초 기다렸다가 보내기, 위치는 10분 동안 다시 찾지 않아 위치 질문이 빨라짐"),
                Item("v0.9.6 (2026-12-21)", "\"여기가 어디야?\" 같은 위치 질문에 휴대폰 위치(도시 이름)를 함께 보내 답하기"),
                Item("v0.9.5 (2026-12-21)", "통역 모드에서 3탭(한 문장 통역) 제외 — 통역은 \"Hi Luma\" 계속 통역만"),
                Item("v0.9.4 (2026-12-21)", "v0.9.3의 설정 이름 변경을 되돌림 (통역 모델·실시간 검색 모델 = Flash / Lite 그대로)"),
                Item("v0.9.2 (2026-12-21)", "설정 › AI 연결에서 통역 모델(Flash 기본/Lite)과 실시간 검색 모델(Lite 기본/Flash)을 따로 고르기"),
                Item("v0.9.1 (2026-12-21)", "실시간 검색은 제미나이만 (피클·Claude Duet 삭제), 검색 비교는 제미나이 Lite·Flash만, 비교 중에는 버튼 잠금"),
                Item("v0.9 (2026-12-21)", "통역은 Gemini Flash로 고정(Lite·폰 음성인식 제외), 검색앱 비교(답 내용·처리 속도) 추가"),
                Item("v0.8.5 (2026-12-21)", "개발자 화면의 통역 엔진 비교 버튼 삭제 (Flash로 결정)"),
                Item("v0.8.4 (2026-12-21)", "통역 속도: 여러 구간을 동시에(최대 3개) AI에 보내고 말한 순서대로 보여 줌, AI 생각 단계를 줄여 빨리 답 받기, 통역 목소리는 앞 문장을 끊지 않고 이어서 읽기"),
                Item("v0.8.3 (2026-12-21)", "계속 통역: 10초 중 짧게 한마디만 한 구간도 건너뛰지 않고 통역"),
                Item("v0.8.2 (2026-12-21)", "통역 기본 엔진을 Gemini Flash로 (엔진 비교: 你想吃什么를 Flash만 정확히 받아씀)"),
                Item("v0.8.1 (2026-12-21)", "계속 통역에서 조용한 구간은 보내지 않음, 엔진 비교 때 최근 녹음 목록에서 '말소리 있음' 녹음을 고르기, 폰 음성인식에 마이크 권한 요청"),
                Item("v0.8 (2026-12-21)", "통역 엔진 선택(Gemini Lite·Flash·폰 음성인식)과 엔진 비교 버튼. 받아쓰기 규칙: 한국어·상대 언어만, 중국어는 한자로, 확실하지 않으면 통역 안 함"),
                Item("v0.7.9 (2026-12-21)", "통역: \"Hi Luma\" = 계속 통역, 3탭 = 한 문장 (설정의 통역 방식 선택은 없앰)"),
                Item("v0.7.8 (2026-12-21)", "통역 방식 선택: 한마디씩(기본, Hi Luma·3탭마다 한 문장) / 계속 듣기. 통역 모드에서 3탭도 통역"),
                Item("v0.7.7 (2026-12-21)", "통역: 한 번에 최대 10초씩 끊어 통역(길게 섞인 소리 때문에 빈 통역이 나던 문제), 빈 음성에 지시문이 돌아오면 무시. 실시간 질문: 검색 없이 답하면 '반드시 검색'으로 다시 묻기, 도시 이름을 영어로"),
                Item("v0.7.6 (2026-12-21)", "질문에는 [저장]한 키만 써요. 키 오류·사진 안 옴 진단 기록"),
                Item("v0.7.5 (2026-12-21)", "API 키·사용량 한도 오류면 같은 질문을 두 번 보내지 않고 바로 이유를 알려 줘요"),
                Item("v0.7.4 (2026-12-21)", "실시간 질문에서 지역을 말하지 않으면 폰 위치의 도시 기준으로 찾기 (도시 이름만 보냄, 위치 권한 필요)"),
                Item("v0.7.3 (2026-12-21)", "통역 고침: 번역 방향을 번역문 글자로 판단(중국어를 한국어 목소리로 읽던 문제), 'Hi Luma'만 들리면 통역 안 함, 말이 조금이라도 들리면 통역. 미리보기 사진 겹침 수정, 시작 연결 4초로 단축, 실시간 검색에서 구글 검색어 기록"),
                Item("v0.7.2 (2026-12-21)", "카메라 위치 조정 버튼: 가운데 십자·격자로 촬영 방향 확인"),
                Item("v0.7.1 (2026-12-21)", "3탭 질문: 통화 마이크 켜질 때 잡음으로 녹음이 일찍 끝나던 문제 수정(처음 0.5초 무시, 말소리 0.2초 이상, 말 끝 1.2초 기다림), 마이크 권한 허용 안내, 못 알아들은 음성은 '다시 말해 주세요'"),
                Item("v0.7 (2026-12-21)", "카메라 켜기(미리보기), 3탭으로 AI 부르기(터치 등록 없앰), 실시간 검색(제미나이 구글 검색 · 피클 · Claude Duet), 인터넷 끊김 자동 재시도·이유 표시, 자연스러운 번역, 빠른 연결, 진단 화면 버튼 위 고정"),
                Item("v0.6 (2026-12-20)", "AI 비서: \"Hi Luma\"·터치로 Gemini에 묻기, 이어폰 사진 보고 답하기, 버튼 1번 사진 설명, 통역, 보관함·서버 올리기 (AI 안경 앱 기능 옮김)"),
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

    // v1.4: 앱과 같은 얼음빛 밝은 화면 (그림만 그래파이트 카드 위에)
    private val ACCENT = Color.parseColor("#2F6BFF")
    private val BG = Color.parseColor("#F3F7FB")
    private val CARD = Color.WHITE
    private val LINE = Color.parseColor("#E6ECF3")
    private val TEXT = Color.parseColor("#12151C")
    private val SUB = Color.parseColor("#5B6472")
    private val GRAPHITE = Color.parseColor("#12151C")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val d = resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        fun round(c: Int, r: Int) = GradientDrawable().apply { setColor(c); cornerRadius = px(r).toFloat() }
        fun tv(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = size; setTextColor(color); if (bold) setTypeface(null, Typeface.BOLD); setLineSpacing(0f, 1.25f)
        }

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(18), px(12), px(18), px(28)); setBackgroundColor(BG) }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(tv("‹", 30f, TEXT, true).apply { setPadding(0, 0, px(14), px(4)); setOnClickListener { finish() } })
        val tcol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        tcol.addView(tv("기능 설명서", 24f, TEXT, true))
        tcol.addView(tv("카메라이어폰 AI 비서앱 · $VERSION", 13f, SUB))
        top.addView(tcol)
        col.addView(top)

        col.addView(EarphoneDiagram(this).apply { background = round(GRAPHITE, 22) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(250)).apply { topMargin = px(16) })

        for (sec in SECTIONS) {
            col.addView(tv(sec.title, 18f, TEXT, true).apply { setPadding(px(4), px(24), 0, px(8)) })
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = GradientDrawable().apply { setColor(CARD); cornerRadius = px(20).toFloat(); setStroke(px(1), Color.parseColor("#DCE4EE")) }; setPadding(px(16), px(6), px(16), px(6)) }
            sec.items.forEachIndexed { i, it ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, px(10), 0, px(10)) }
                if (it.num != null) row.addView(TextView(this).apply {
                    text = it.num; textSize = 13f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD)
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
        col.addView(tv("닫기", 16f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; background = round(GRAPHITE, 16); setPadding(0, px(14), 0, px(14)); setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(24) })
        setContentView(ScrollView(this).apply { setBackgroundColor(BG); addView(col) })
    }
}

/** 목걸이형 오픈 이어폰 옆모습 + 부품 번호 */
class EarphoneDiagram(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val BODY = Color.parseColor("#3A404C"); private val EDGE = Color.parseColor("#C9D1DC")
    private val ACCENT = DiagActivity.ACCENT; private val AMBER = Color.parseColor("#FF9F43")
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val lead = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5C6575"); strokeWidth = 1.5f * d }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = DiagActivity.BG; textSize = 12 * d; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = DiagActivity.TEXT; textSize = 12 * d; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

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
