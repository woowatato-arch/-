package com.worktime.app

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
        AccountCard(vm) { toast(it) }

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

/** Supabase 계정: 로그인하면 웹앱과 같은 기록을 씀 */
@Composable
private fun AccountCard(vm: WorkViewModel, toast: (String) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var info by remember { mutableStateOf("") }
    var showPw by remember { mutableStateOf(false) }
    val account = vm.account

    Card(Modifier.fillMaxWidth(), border = BorderStroke(2.dp, AppBlue)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("계정 · 동기화", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (account == null) {
                Text(
                    "로그인하면 기록이 인터넷(Supabase)에 저장돼서 웹앱(PC)과 같은 기록을 볼 수 있어요. 폰을 바꿔도 다시 로그인하면 그대로예요.",
                    style = MaterialTheme.typography.bodyMedium, color = Color.DarkGray,
                )
                OutlinedTextField(
                    value = email, onValueChange = { email = it.trim() },
                    label = { Text("이메일") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password, onValueChange = { password = it },
                    label = { Text("비밀번호 (6자 이상)") }, singleLine = true,
                    visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { TextButton(onClick = { showPw = !showPw }) { Text(if (showPw) "숨기기" else "보기") } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !vm.busy, onClick = {
                        if (!email.contains('@')) { toast("이메일을 입력해 주세요"); return@Button }
                        info = ""
                        vm.signIn(email, password) { info = it; toast(it) }
                    }) { Text("로그인") }
                    OutlinedButton(enabled = !vm.busy, onClick = {
                        if (!email.contains('@')) { toast("이메일을 입력해 주세요"); return@OutlinedButton }
                        if (password.length < 6) { toast("비밀번호는 6자 이상이어야 해요"); return@OutlinedButton }
                        vm.signUp(email, password) { info = it }
                    }) { Text("처음이에요 (가입)") }
                }
                if (info.isNotBlank()) Text(info, color = AppBlue, fontWeight = FontWeight.Bold)
            } else {
                Text("로그인됨: $account", fontWeight = FontWeight.Bold, color = AppBlue)
                Text("웹앱(PC)에서도 같은 이메일로 로그인하면 기록이 똑같이 보여요.", style = MaterialTheme.typography.bodyMedium, color = Color.DarkGray)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !vm.busy, onClick = { vm.sync(manual = true) }) { Text(if (vm.busy) "동기화 중…" else "지금 동기화") }
                    OutlinedButton(onClick = {
                        if (!vm.signOut()) toast("아직 서버로 못 보낸 기록이 있어요. 인터넷 연결 후 '지금 동기화'를 먼저 눌러 주세요")
                    }) { Text("로그아웃") }
                }
            }
            if (vm.syncMessage.isNotBlank()) Text(vm.syncMessage, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        }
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
