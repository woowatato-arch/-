# AI 이어폰 2단계(AI 비서) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 진단 앱(v0.5)을 안경 앱(v0.18) 수준의 AI 비서 'AI 이어폰' v0.6으로 만든다 — "Hi Luma"·터치로 Gemini에 묻고, 필요하면 이어폰 사진(22 31)을 보여 주고, 답을 이어폰으로 들려준다.

**Architecture:** `glasses/android`의 v0.18 소스를 `earphone/android`(패키지 `com.siwhan.earphone`)로 옮기고, 기기 의존 부분만 바꾼다: 연결(E12 BLE 주소), 버튼 신호(F8 대신 22/42), 터치 호출(등록한 신호 + 블루투스 통화 마이크 녹음). 1단계 진단 화면은 `DiagActivity`로 남겨 설정 › 개발자 화면에서 연다. 기기와 무관한 판단 로직은 순수 클래스로 빼서 JVM 테스트한다.

**Tech Stack:** Kotlin, Android SDK 34 (minSdk 26), Concentus 1.0.2(Opus), Gemini REST, Supabase REST, JUnit 4, GitHub Actions

**Spec:** `docs/superpowers/specs/2026-12-20-earphone-design.md` (8절이 2단계 변경), 근거 기록 `earphone/PROJECT.md`

## Global Constraints
- `earphone-dev` 브랜치에서만 커밋·push. main·릴리즈 금지(사용자 지시 전).
- 로컬에 Android SDK·Maven 접속이 없으므로 빌드·테스트는 push 후 GitHub Actions(`earphone-apk`) 결과로 확인. 테스트 결과는 `LogicTest > … PASSED` 줄로 센다.
- 앱 이름 'AI 이어폰', versionName `0.6`, versionCode `9`. 모든 화면 글자 한국어, '안경' → '이어폰'.
- 기능 설명서(`ManualActivity` SECTIONS·VERSION + 이어폰 그림)를 함께 고친다.
- 안경 앱(`glasses/`) 파일은 수정하지 않는다.
- 사진·영상은 자동 업로드 금지, 사용자가 골라서 올린다. API 키는 코드·기록에 넣지 않는다(사용자가 설정에 입력).
- 이어폰 Wi-Fi 파일 가져오기는 범위 밖.

## Review Focus
1. "Hi Luma" 뒤 말을 안 하면(97만 오고 무음) → 5초 뒤 취소하고 `56`을 보내 마이크를 꺼야 한다(안경 VoiceGate END_NO_SPEECH 흐름이 그대로 동작하는지).
2. 사용자가 직접 버튼 1번을 눌러 생긴 `22 01`과 앱이 보낸 `22 31`의 응답 `22 01`을 섞으면 안 된다 → 앱이 22 31을 보낸 뒤 5초 안의 22 01은 '앱 요청'으로 본다. (Task 4 테스트)
3. 터치를 등록하지 않았거나 다른 터치(음량 밀기)가 오면 AI가 켜지면 안 된다. (Task 5 테스트)
4. 블루투스 통화 마이크(SCO)를 못 켜면(이어폰이 통화 연결 안 됨) 조용히 멈추지 말고 "통화 마이크를 켤 수 없어요"를 보여 준다. (Task 5 수동 확인)
5. 이어폰 BLE가 끊겼다 다시 켜지면 자동으로 다시 붙어야 한다(안경 앱의 autoConnect 재시도 유지). (Task 2 수동 확인)

---

### Task 1: 안경 앱 옮기기 + 진단 화면 분리

**Files:**
- Copy → modify: `glasses/android/app/src/main/java/com/siwhan/glasses/{MainActivity,Gemini,OpusWav,VoiceGate,Cloud,UploadActivity,Protocol}.kt` → `earphone/android/app/src/main/java/com/siwhan/earphone/` (package 변경, '안경'→'이어폰', 'Genimiro'→'GlassX', M89 문구 제거)
- Rename: 현재 `earphone/.../MainActivity.kt` → `DiagActivity.kt` (클래스명만 변경)
- Copy: `glasses/android/app/src/main/res/drawable/ic_*.xml` (ic_glasses 제외, ic_fg는 이어폰 것 유지)
- Modify: `earphone/android/app/build.gradle.kts` (concentus 의존 추가, version 0.6/9), `AndroidManifest.xml` (Upload·Diag·Manual 액티비티, RECORD_AUDIO·MODIFY_AUDIO_SETTINGS 권한)
- Modify: 새 `MainActivity` 설정의 '개발자 화면' 목록에 "1단계 진단 화면" 줄 → `DiagActivity`

**Interfaces:**
- Produces: `Protocol` (안경 것 + `object` 이름 유지), `MainActivity`의 `onData(c, v)`, `send(bytes, label)`, `runAsk(wav: File?, jpg: File?)`, `onPhoto(v)` — 이후 Task가 이 함수들을 고친다.

- [ ] Step 1: 파일 복사·패키지 변경 후 `grep -rn "glasses\|안경\|M89\|Genimiro" earphone/android/app/src/main/java` → 남은 줄은 주석에서 '안경 앱과 같음' 설명뿐이어야 함
- [ ] Step 2: push → Actions 빌드 성공, 기존 테스트 15개 PASSED
- [ ] Step 3: Commit `AI 이어폰 v0.6 준비: 안경 앱 옮기기, 진단 화면 분리`

### Task 2: 이어폰 연결 (E12 BLE)

**Files:**
- Create: `.../EarphoneId.kt`
- Modify: `.../MainActivity.kt` (`startScan`, 홈 연결 문구, 기기 정보 표시)
- Test: `LogicTest.kt`

**Interfaces:**
- Produces: `object EarphoneId { fun isEarphone(name: String?): Boolean; fun model(info64: ByteArray): String }` — 이름이 `E12-`로 시작하면 true(대소문자 무시); 64 응답 `54 32 00 00 59 33 30 32` → `"T2 / Y302"`

- [ ] Step 1: 테스트 `earphoneName` (E12-91CF→true, e12-0001→true, Glasses_3154→false, null→false), `modelFromInfo` (위 바이트→"T2 / Y302")
- [ ] Step 2: push → FAIL(Unresolved reference) 확인
- [ ] Step 3: 구현. `startScan`: 저장된 주소(prefs `addr`)가 있으면 `getRemoteDevice(addr)`로 바로 `connect`, 없으면 BLE 검색에서 `EarphoneId.isEarphone(name)`인 첫 기기에 연결하고 주소 저장. 홈 제목 "이어폰 연결됨 (E12-91CF)". 연결 뒤 초기 명령은 GlassX 순서: 17 00 → 64 → 55 → 48 00 → 95 → 69 → 59(현재 시각)
- [ ] Step 4: push → PASS
- [ ] Step 5: 폰 수동 확인: 앱을 켜면 자동 연결, 이어폰 전원 껐다 켜면 다시 연결(Review Focus 5)
- [ ] Step 6: Commit `이어폰 BLE 자동 연결`

### Task 3: 사진 조립을 순수 클래스로

**Files:**
- Create: `.../PhotoAssembler.kt`
- Modify: `.../MainActivity.kt` (`onPhoto`가 PhotoAssembler 사용), `.../DiagActivity.kt`·`Ble.kt` (AA15에서만 사진 조립 — JpegCatcher 대신 PhotoAssembler)
- Test: `LogicTest.kt`

**Interfaces:**
- Produces: `class PhotoAssembler { fun feed(frame: ByteArray): ByteArray? }` — `52 58 [len2] [97|98|99] …` 한 조각씩 받아, 97에서 크기(4B BE) 기억, 98에서 `body[5 until size-1]` 이어 붙임, 99에서 크기만큼 잘라 반환. 97 없이 98/99가 오면 null.

- [ ] Step 1: 테스트 `assemblesGlassesFraming` — 97(크기 6) + 98(위치 0, 데이터 `FF D8 01 02 FF D9`) + 99 → `FF D8 01 02 FF D9`; `ignoresChunkWithoutStart` — 98·99만 → null
- [ ] Step 2: FAIL 확인 → Step 3: 구현(안경 `onPhoto` 로직 그대로) → Step 4: PASS
- [ ] Step 5: Commit `사진 조립(97/98/99) 정리`

### Task 4: 버튼 1번 사진 → AI 설명

**Files:**
- Create: `.../ShotTracker.kt`
- Modify: `.../MainActivity.kt` (0x22/0x42 처리, 설정 '버튼 1번 동작': 장면 설명 / 글자 번역 / 사진 저장만 — 안경 `front_mode`와 같은 키·값)
- Test: `LogicTest.kt`

**Interfaces:**
- Produces: `class ShotTracker(private val now: () -> Long) { fun appRequested(); fun onShot22(): Boolean }` — `onShot22()`는 사용자가 버튼으로 찍은 것이면 true, `appRequested()` 뒤 5,000ms 안이면 false

- [ ] Step 1: 테스트 `userShotWhenNoRequest` → true, `appShotWithin5s` (요청 후 1초) → false, `userShotAfter5s` (요청 후 6초) → true
- [ ] Step 2: FAIL → Step 3: 구현. MainActivity: `22 31` 보낼 때 `appRequested()`; `22` 수신에서 `onShot22()`가 true이고 동작이 0/1이면 `frontPending=true`, 이어서 `42`가 오면 300ms 뒤 `photoAndDescribe("버튼 1번", mode)` (안경 흐름 재사용)
- [ ] Step 4: PASS → Step 5: Commit `버튼 1번 사진 뒤 AI 설명`

### Task 5: 터치로 AI 부르기 (등록한 터치 + 통화 마이크)

**Files:**
- Create: `.../TouchPattern.kt`, `.../ScoRecorder.kt`
- Modify: `.../MainActivity.kt` (설정 '터치로 AI 부르기' 스위치 + [터치 등록], 69/45 신호 전달)
- Test: `LogicTest.kt`

**Interfaces:**
- Produces:
  - `class TouchPattern { fun signature(frames: List<Pair<Int, ByteArray>>): String; fun matches(saved: String?, frames: List<Pair<Int, ByteArray>>): Boolean }` — 300ms 안에 온 69·45 프레임을 묶어 서명 `"69:0E|45:000000010000000000"` 꼴로 만든다(69는 첫 데이터 바이트만, 45는 앞 9바이트 hex). 저장 값이 null이면 항상 false.
  - `class ScoRecorder(ctx: Context) { fun start(onReady: (Boolean) -> Unit); fun stop(out: File): File? }` — `AudioManager.setCommunicationDevice(BT_SCO)`(API 31+) 또는 `startBluetoothSco`(그 이하)로 통화 마이크를 켜고 16kHz 모노 `AudioRecord`로 녹음, WAV로 저장. 3초 안에 SCO가 안 켜지면 `onReady(false)`
- [ ] Step 1: 테스트 `signatureFromTap` (69 `0E 0A 0F` + 45 `00 00 00 01 00…` → `"69:0E|45:000000010000000000"`), `noMatchWithoutSaved`, `swipeDoesNotMatchTap` (45 `00 00 00 00 01…` 서명 ≠ 탭 서명)
- [ ] Step 2: FAIL → Step 3: 구현. 등록: [터치 등록] 누르고 원하는 터치 1번 → 서명 저장(prefs `touch_sig`), 화면에 "등록됨". 호출: 서명 일치 → `ScoRecorder.start` → 성공이면 "🎤 듣고 있어요" + VoiceGate 대신 녹음 중 무음 1.2초/최대 20초로 끝 → `runAsk(wav, null)`(사진 판단은 기존 `decideThenAsk` 재사용) → 끝나면 SCO 끄기. 실패면 "통화 마이크를 켤 수 없어요 (이어폰이 휴대폰에 통화용으로 연결됐는지 확인)"
- [ ] Step 4: PASS
- [ ] Step 5: 폰 수동 확인: 등록한 터치로 질문·답변, 음량 밀기로는 안 켜짐(Review Focus 3·4)
- [ ] Step 6: Commit `터치로 AI 부르기`

### Task 6: 서버 파티션, 설명서, 기록

**Files:**
- Supabase(woowatato-main, `mzhratkvmopaeoimprcv`): 마이그레이션 `earphone_partition` — 스키마 `earphone`, 표 `earphone.media`(glasses.media와 같은 열·RLS 본인 것만), 비공개 버킷 `earphone`(50MB) + 정책 `{uid}/…`만. API 노출 스키마에 `earphone` 추가
- Modify: `.../Cloud.kt` (BUCKET·Profile `earphone`), `.../UploadActivity.kt` 문구
- Modify: `.../ManualActivity.kt` (VERSION "v0.6 (2026-12-20)", SECTIONS: 처음 준비(GlassX 강제 중지·자동 연결) / AI에게 묻기("Hi Luma", 터치 등록) / 버튼 1번 / 통역 / 소리 / 보관함·서버 / 알아 둘 점 / 버전 기록), `EarphoneDiagram` 유지
- Modify: `earphone/PROJECT.md` (10절 v0.6, 다음 목표: Wi-Fi 가져오기), `earphone/README.md`

- [ ] Step 1: `glasses` 스키마의 표·정책을 `list_tables`·SQL로 읽고 같은 구조로 마이그레이션 적용 → `select count(*) from earphone.media` 가 0
- [ ] Step 2: 앱 수정 후 push → 빌드 성공, 테스트 전부 PASSED(15 + 새 9 = 24)
- [ ] Step 3: Commit `AI 이어폰 v0.6: 서버 파티션, 설명서`
