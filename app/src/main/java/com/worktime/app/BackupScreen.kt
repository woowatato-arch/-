package com.worktime.app

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun BackupScreen(vm: WorkViewModel) {
    val context = LocalContext.current
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    // CSV 내보내기 범위: 현재 월(값) 또는 전체(null)
    var csvMonth by remember { mutableStateOf<YearMonth?>(null) }
    var confirmRestore by remember { mutableStateOf(false) }

    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            toast(if (vm.exportCsv(uri, csvMonth)) "CSV 파일을 저장했어요" else "저장에 실패했어요")
        }
    }
    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            toast(if (vm.exportBackup(uri)) "백업 파일을 저장했어요" else "백업에 실패했어요")
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val n = vm.importBackup(uri)
            toast(if (n != null) "${n}건의 기록을 복원했어요" else "올바른 백업 파일이 아니에요")
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("저장된 기록: ${vm.records.size}일", color = Color.Gray)

        BackupCard(
            title = "CSV 내보내기",
            desc = "엑셀에서 열 수 있는 표 파일로 저장해요. 합계와 항목별 횟수가 함께 들어가요.",
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    csvMonth = vm.month
                    csvLauncher.launch("근무시간_${vm.month}.csv")
                }) { Text("${vm.month.monthValue}월만") }
                OutlinedButton(onClick = {
                    csvMonth = null
                    csvLauncher.launch("근무시간_전체.csv")
                }) { Text("전체 기록") }
            }
        }

        BackupCard(
            title = "백업",
            desc = "모든 기록을 백업 파일(JSON)로 저장해요. 휴대폰을 바꾸거나 앱을 다시 설치할 때 사용하세요. Google 드라이브에도 바로 저장할 수 있어요.",
        ) {
            Button(onClick = {
                backupLauncher.launch("근무시간_백업_${LocalDate.now()}.json")
            }) { Text("백업 파일 저장") }
        }

        BackupCard(
            title = "복원",
            desc = "백업 파일의 기록을 불러와요. 같은 날짜의 기록은 백업 내용으로 바뀌고, 나머지 기록은 그대로 유지돼요.",
        ) {
            OutlinedButton(onClick = { confirmRestore = true }) { Text("백업 파일 불러오기") }
        }
    }

    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text("백업 복원") },
            text = { Text("같은 날짜에 이미 입력된 기록은 백업 파일의 내용으로 바뀌어요. 계속할까요?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = false
                    restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                }) { Text("파일 선택") }
            },
            dismissButton = {
                TextButton(onClick = { confirmRestore = false }) { Text("취소") }
            },
        )
    }
}

@Composable
private fun BackupCard(title: String, desc: String, actions: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                desc,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.DarkGray,
                modifier = Modifier.padding(top = 4.dp),
            )
            Spacer(Modifier.height(12.dp))
            actions()
        }
    }
}
