package com.worktime.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 공유·설치 안내에 쓰는 주소 */
object AppLinks {
    const val APK = "https://github.com/woowatato-arch/-/releases/download/latest/shinyoung-worktime.apk"
    const val GUIDE = "https://github.com/woowatato-arch/-/releases/tag/latest"
    private const val KAKAO = "com.kakao.talk"

    val shareText = """
        [신영엘에스 근무기록] 앱 설치 안내

        근무시간·추가근무·연차·예상 급여를 기록하는 안드로이드 앱이에요.

        ① 아래 주소를 눌러 앱 파일을 받으세요
        $APK

        ② 다운로드가 끝나면 알림(또는 내 파일 > 다운로드)에서 shinyoung-worktime.apk 를 누르세요
        ③ '출처를 알 수 없는 앱' 화면이 나오면 [설정] > '이 출처 허용'을 켜고 뒤로 가서 [설치]
        ④ 'Play 프로텍트' 경고가 나오면 [세부정보 더보기] > [무시하고 설치]

        ※ 카카오톡에서 받기가 안 되면 오른쪽 위 ⋮ > '다른 브라우저로 열기'
        ※ 설치 안내 자세히: $GUIDE
    """.trimIndent()

    fun shareKakao(context: Context) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, shareText)
            .setPackage(KAKAO)
        try {
            context.startActivity(i)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "카카오톡이 없어서 다른 앱 목록을 보여드려요", Toast.LENGTH_SHORT).show()
            shareOther(context)
        }
    }

    fun shareOther(context: Context) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "신영엘에스 근무기록 앱 설치 안내")
            .putExtra(Intent.EXTRA_TEXT, shareText)
        context.startActivity(Intent.createChooser(i, "앱 공유하기"))
    }

    fun open(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "인터넷 브라우저를 열 수 없어요", Toast.LENGTH_SHORT).show()
        }
    }
}

/** 공유 창: 카카오톡 / 다른 앱 / 설치 안내 */
@Composable
fun ShareDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("앱 공유하기", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("받는 사람에게 앱 받는 주소와 설치 방법이 함께 전달돼요.", color = Color.DarkGray)
                Button(
                    onClick = { AppLinks.shareKakao(context); onDismiss() },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFEE500), contentColor = Color(0xFF191919)),
                ) { Text("카카오톡으로 보내기", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                OutlinedButton(
                    onClick = { AppLinks.shareOther(context); onDismiss() },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text("문자·다른 앱으로 보내기") }
                OutlinedButton(
                    onClick = { AppLinks.open(context, AppLinks.GUIDE) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text("설치 안내 페이지 열기") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
    )
}

private data class ManualSection(val title: String, val lines: List<String>)

private val MANUAL = listOf(
    ManualSection("처음 시작하기", listOf(
        "앱 아래쪽 탭: 달력 · 통계 · 연간 · 연차 · 급여 · 백업",
        "먼저 '급여' 탭의 급여 설정에서 기본급과 시간당 단가를 넣어 두면 예상 급여가 계산돼요.",
        "기록은 이 휴대폰 안에만 저장돼요. 가끔 '백업' 탭에서 백업 파일을 저장해 두세요.",
    )),
    ManualSection("하루 근무 입력 (달력)", listOf(
        "달력에서 날짜를 누르면 입력 창이 열려요. 버튼을 누르는 즉시 저장돼요.",
        "맨 위에서 근무지역을 고르세요. 목록에 없으면 '기타'를 누르고 직접 적어요.",
        "'기본근무'는 08:30~17:30, 8시간이에요. 쉬는 날은 꺼 두세요.",
        "추가근무(조출, 잔업, 캔잔업, 야간근무, 휴일근무 등)는 해당 버튼을 눌러요. 여러 개를 함께 고를 수 있어요.",
        "목록에 없는 잔업은 '추가 잔업'에서 −/＋로 0.5시간씩 더해요.",
        "메모는 선택이에요. 잘못 넣은 날은 '기록 삭제'를 눌러요.",
        "달력 칸의 파란 숫자는 기본, 빨간 숫자는 추가, 아래 숫자는 합계 시간이에요.",
    )),
    ManualSection("휴가·연차", listOf(
        "입력 창에서 연차·반차·여름휴가·겨울휴가·경조휴가를 고를 수 있어요.",
        "'연차' 탭에서 그해 기초 연차와 월별 계획을 넣으면, 달력에 쓴 연차·반차로 사용과 잔여가 자동 계산돼요.",
        "공휴일은 달력에 빨간색으로 나와요.",
    )),
    ManualSection("통계와 연간 기록", listOf(
        "'통계' 탭: 이번 달 근무일수, 기본·추가·총 시간, 항목별 횟수, 근무지역별 일수.",
        "'연간' 탭: 1년 동안의 월별 근무시간과 항목별·지역별 합계. 달을 누르면 그 달 달력으로 가요.",
    )),
    ManualSection("예상 급여", listOf(
        "'급여' 탭에서 이번 달 수입(기본급·연장·야간·만근·기타 수당)과 공제(세금·4대보험·조합비), 실수령액을 봐요.",
        "만근수당은 그달 만근 여부를 자동으로 확인해요. 기타장려수당은 달마다 직접 넣어요.",
        "소득세는 간이세액표를 바탕으로 한 추정치라 실제 명세서와 조금 다를 수 있어요.",
    )),
    ManualSection("백업 · 휴대폰 바꿀 때", listOf(
        "'백업' 탭 > '백업 파일 저장'으로 모든 기록을 파일 하나로 저장해요. 카카오톡 나에게 보내기나 드라이브에 올려 두면 안전해요.",
        "새 휴대폰에서는 앱 설치 후 '백업 파일 불러오기'로 그 파일을 고르면 기록이 돌아와요.",
        "엑셀로 보려면 CSV 내보내기(이번 달/전체)를 써요.",
    )),
    ManualSection("앱 업데이트", listOf(
        "새 버전을 설치하기 전에 꼭 백업 파일을 먼저 저장하세요.",
        "설치가 안 되면 기존 앱을 지우고 새로 설치한 뒤 백업 파일을 불러오세요.",
    )),
    ManualSection("다른 사람에게 앱 주기", listOf(
        "위쪽 '공유' 버튼 > '카카오톡으로 보내기'를 누르고 받을 사람을 고르세요.",
        "받는 사람은 메시지의 주소를 눌러 앱 파일을 받은 뒤 안내 순서대로 설치하면 돼요.",
        "기록은 각자 휴대폰에만 저장되고 서로 보이지 않아요.",
    )),
)

/** 앱 사용 설명서 (전체 화면) */
@Composable
fun ManualScreen(onClose: () -> Unit, onShare: () -> Unit) {
    BackHandler(onBack = onClose)
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text("사용 설명서", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = AppBlue,
                modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("닫기", fontSize = 16.sp) }
        }
        MANUAL.forEachIndexed { i, s ->
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${i + 1}. ${s.title}", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = AppBlue)
                    s.lines.forEach { line ->
                        Row {
                            Text("•", color = AppBlue, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp))
                            Text(line, fontSize = 15.sp, lineHeight = 22.sp)
                        }
                    }
                }
            }
        }
        Button(onClick = onShare, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("이 앱 공유하기", fontSize = 16.sp) }
        Text("신영엘에스 근무기록 1.3 · 제작 김시환", color = Color.Gray, fontSize = 13.sp,
            modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
    }
}
