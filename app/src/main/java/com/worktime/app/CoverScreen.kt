package com.worktime.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

const val APP_MAKER = "김시환"
const val APP_MADE = "2026년 12월"
private val CoverYellow = Color(0xFFF5B400)

/** 앱을 열 때 나오는 표지 화면. 2.5초 뒤 또는 누르면 닫힘 */
@Composable
fun CoverScreen(onDone: () -> Unit) {
    val drive = remember { Animatable(0f) }
    LaunchedEffect(Unit) { drive.animateTo(1f, tween(1100)) }
    LaunchedEffect(Unit) { delay(2500); onDone() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2A63C9), Color(0xFF1747A6), Color(0xFF0D2C6E))))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDone() },
    ) {
        // 창고 바닥
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.22f)
                .background(Color(0xFF0B2459)),
        ) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(CoverYellow))
        }

        Column(
            Modifier
                .align(Alignment.Center)
                .padding(bottom = 60.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(R.drawable.forklift),
                contentDescription = "상자를 실은 지게차",
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .graphicsLayer { translationX = (1f - drive.value) * -120f }
                    .alpha(drive.value),
            )
            Spacer(Modifier.height(18.dp))
            Text("신영엘에스", color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text("근 무 기 록", color = CoverYellow, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
            Text("화면을 누르면 시작해요", color = Color.White.copy(alpha = 0.75f), fontSize = 14.sp, modifier = Modifier.padding(top = 26.dp))
        }

        // 오른쪽 아래: 제작자·제작년월
        Column(
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 20.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text("제작 $APP_MAKER", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(APP_MADE, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
        }
    }
}
