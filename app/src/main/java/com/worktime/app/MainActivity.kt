package com.worktime.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    private val vm: WorkViewModel by viewModels()

    /** 앱을 열 때마다 계정의 최신 기록을 받아옴 */
    override fun onResume() {
        super.onResume()
        vm.sync()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            WorkTimeTheme {
                var showCover by rememberSaveable { mutableStateOf(true) }
                if (showCover) CoverScreen { showCover = false } else WorkTimeApp()
            }
        }
    }
}

val AppBlue = Color(0xFF1E5AA8)

@Composable
fun WorkTimeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = AppBlue,
            onPrimary = Color.White,
            primaryContainer = Color(0xFFDCE7F7),
            onPrimaryContainer = Color(0xFF0B2A52),
            secondaryContainer = Color(0xFFDCE7F7),
            background = Color(0xFFF7F8FA),
            surface = Color.White,
        ),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkTimeApp(vm: WorkViewModel = viewModel()) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showManual by rememberSaveable { mutableStateOf(false) }
    var showShare by rememberSaveable { mutableStateOf(false) }
    if (showShare) ShareDialog { showShare = false }
    if (showManual) {
        ManualScreen(onClose = { showManual = false }, onShare = { showShare = true })
        return
    }
    val titles = listOf("달력", "통계", "연간", "연차", "급여", "백업")
    val icons = listOf("📅", "📊", "🗓️", "🌴", "💰", "💾")

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("신영엘에스 근무기록", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 17.sp, maxLines = 1) },
                navigationIcon = {
                    TextButton(onClick = { showManual = true }) { Text("사용법", color = Color.White, fontSize = 15.sp) }
                },
                actions = {
                    TextButton(onClick = { showShare = true }) { Text("공유", color = Color.White, fontSize = 15.sp) }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = AppBlue,
                    titleContentColor = Color.White,
                ),
            )
        },
        bottomBar = {
            NavigationBar {
                titles.forEachIndexed { i, title ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(icons[i], fontSize = 20.sp) },
                        label = { Text(title, fontSize = 11.sp, maxLines = 1) },
                    )
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            when (tab) {
                0 -> CalendarScreen(vm)
                1 -> StatsScreen(vm)
                2 -> YearScreen(vm) { ym -> vm.goToMonth(ym); tab = 0 }
                3 -> LeaveScreen(vm) { r -> vm.goToMonth(java.time.YearMonth.from(r.date)); tab = 0 }
                4 -> PayScreen(vm)
                else -> BackupScreen(vm)
            }
        }
    }
}
