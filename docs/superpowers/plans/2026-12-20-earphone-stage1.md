# AI 이어폰 1단계(진단 앱) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 카메라 이어폰(GlassX "Smart AI Headphones")에 연결해 BLE 구조와 버튼·터치·사진·마이크 신호를 원본 그대로 기록·공유하는 진단 앱 'AI 이어폰' v0.1을 만든다.

**Architecture:** `glasses/android`와 같은 구조의 독립 안드로이드 앱을 `earphone/android`에 만든다(패키지 `com.siwhan.earphone`). 기기와 무관한 순수 로직(헥스 표시, 프레임 추정, JPEG 조각 모으기, 기록 형식)은 JVM 단위 테스트로 검증하고, BLE·미디어 버튼 부분은 실제 폰에서 확인한다. 2단계(AI 비서) 계획은 이 앱으로 통신 방식을 분석한 뒤 따로 쓴다.

**Tech Stack:** Kotlin, Android SDK 34 (minSdk 26), Gradle 8.9 / AGP, JUnit 4, GitHub Actions

**Spec:** `docs/superpowers/specs/2026-12-20-earphone-design.md`

## Global Constraints
- 저장소 `earphone/` 폴더, 빌드는 `earphone-dev` 브랜치. **main에 push하지 않는다**(사용자 지시 후에만).
- 워크플로 `earphone-apk.yml`: `earphone-dev` push 시 빌드 → `earphone-apk` 브랜치에 `earphone.apk` 보관, 릴리즈는 main일 때만 (`glasses-apk.yml`과 같은 형태).
- 앱 이름 'AI 이어폰', versionName `0.1`, versionCode `1`.
- 모든 화면 글자·기록 설명은 한국어.
- 기능 설명서(`ManualActivity`)를 처음부터 넣고, 이어폰 그림(벡터)을 포함. 앱을 고칠 때마다 함께 고친다.
- 서버 업로드·Gemini·호출어는 1단계에 넣지 않는다(2단계).
- API 키·개인정보를 코드·기록 파일에 넣지 않는다.

## Review Focus
1. 이어폰이 BLE 검색에 안 잡힘(안경과 같은 경우) → 등록된(페어링된) 기기 목록에서 골라 주소로 바로 연결돼야 한다. (Task 3 수동 확인 항목)
2. 알림 특성이 여러 개일 때 CCCD 쓰기를 동시에 하면 일부가 조용히 실패 → 순서대로 하나씩 켜고, 실패한 특성을 기록에 남겨야 한다. (Task 3 `DescriptorQueue` 테스트)
3. 사진 조각이 순서가 바뀌거나 중간에 끊김 → 망가진 JPEG를 저장하지 말고 "불완전" 표시. (Task 2 `JpegCatcher` 테스트)
4. 다른 앱에서 음악 재생 중 터치 → 우리 앱이 못 받는 게 정상이며, 받지 못했다고 앱이 오해하게 하면 안 됨: 기록에 "미디어 버튼 수신 대기(다른 앱 재생 중이면 안 옴)" 상태를 표시. (Task 4 수동 확인)
5. 기록이 길어져 공유 실패/앱 느려짐 → 화면 표시는 최근 500줄, 파일은 전부 저장. (Task 2 `LogBook` 테스트)

---

### Task 1: 프로젝트 뼈대와 빌드

**Files:**
- Create: `earphone/android/settings.gradle.kts`, `earphone/android/build.gradle.kts`, `earphone/android/gradle.properties` (glasses에서 복사, 이름만 변경)
- Create: `earphone/android/app/build.gradle.kts` (namespace·applicationId `com.siwhan.earphone`, versionCode 1, versionName "0.1", `testImplementation("junit:junit:4.13.2")`, `androidx.core:core:1.13.1`)
- Create: `earphone/android/app/src/main/AndroidManifest.xml` (glasses의 블루투스·인터넷 권한 + FileProvider, Activity: Main, Manual)
- Create: `earphone/android/app/src/main/res/values/strings.xml` (`app_name` = "AI 이어폰"), `res/xml/file_paths.xml`, 런처 아이콘(벡터)
- Create: `earphone/android/app/src/main/java/com/siwhan/earphone/MainActivity.kt` (빈 화면 + 제목)
- Create: `.github/workflows/earphone-apk.yml`
- Create: `earphone/README.md` (한 줄 소개, 브랜치·APK 위치)

- [ ] Step 1: 위 파일 작성, 워크플로는 `glasses-apk.yml`의 `glasses`를 `earphone`으로 바꾸고 branches를 `[main, earphone-dev]`, 릴리즈 이름 "AI 이어폰 APK".
- [ ] Step 2: `cd earphone/android && gradle assembleDebug testDebugUnitTest --no-daemon` → BUILD SUCCESSFUL (로컬에 SDK가 없으면 push 후 Actions 결과로 확인).
- [ ] Step 3: Commit `AI 이어폰 v0.1 뼈대`.

### Task 2: 기록·분석 순수 로직 (JVM 테스트)

**Files:**
- Create: `earphone/android/app/src/main/java/com/siwhan/earphone/Hex.kt`
- Create: `.../FrameGuess.kt`, `.../JpegCatcher.kt`, `.../LogBook.kt`
- Test: `earphone/android/app/src/test/java/com/siwhan/earphone/LogicTest.kt`

**Interfaces:**
- Produces:
  - `object Hex { fun of(b: ByteArray, max: Int = 64): String; fun parse(s: String): ByteArray? }` — 공백 구분 대문자, 넘치면 `…(+N)`; parse는 공백·콤마 허용, 잘못되면 null
  - `object FrameGuess { fun describe(b: ByteArray): String }` — 알려진 틀을 이름으로: `AB55`/`AC55`(안경 방식, 명령 바이트 표시), `5258…5852`(안경 사진), JPEG 시작 `FFD8`/끝 `FFD9` 포함, ASCII로 읽히면 글자, 아니면 `"모름"`
  - `class JpegCatcher { fun feed(b: ByteArray): ByteArray?; val broken: Int }` — 조각에서 `FF D8 FF`부터 `FF D9`까지 모아 완성 JPEG 반환; 시작 없이 끝만 오거나 2MB 넘으면 버리고 `broken++`
  - `class LogBook(private val file: java.io.File) { fun add(src: String, uuid: String, b: ByteArray); fun note(text: String); fun recent(): List<String>; val count: Int }` — 한 줄 형식 `HH:mm:ss.SSS [src] uuid끝4자리 | hex | describe`, `recent()`는 최근 500줄, 파일에는 전부 추가 기록

- [ ] Step 1: 실패하는 테스트 작성
```kotlin
@Test fun hexRoundTrip() { assertEquals("AB 55 00 02", Hex.of(byteArrayOf(0xAB.toByte(),0x55,0,2))); assertArrayEquals(byteArrayOf(0xAB.toByte(),0x55), Hex.parse("ab 55")); assertNull(Hex.parse("zz")) }
@Test fun guessGlassesFrame() { assertTrue(FrameGuess.describe(Hex.parse("AC 55 00 02 F8 01 F9")!!).startsWith("AC55 명령 F8")) }
@Test fun guessUnknown() { assertEquals("모름", FrameGuess.describe(byteArrayOf(1,2,3))) }
@Test fun jpegAcrossChunks() { val c = JpegCatcher(); assertNull(c.feed(Hex.parse("00 FF D8 FF E0 11")!!)); val j = c.feed(Hex.parse("22 FF D9 00")!!)!!; assertArrayEquals(Hex.parse("FF D8 FF E0 11 22 FF D9"), j) }
@Test fun jpegEndWithoutStartIsBroken() { val c = JpegCatcher(); assertNull(c.feed(Hex.parse("11 FF D9")!!)); assertEquals(1, c.broken) }
@Test fun logBookKeeps500OnScreenAllInFile() { val f = createTempFile(); val l = LogBook(f); repeat(600) { l.note("n$it") }; assertEquals(500, l.recent().size); assertEquals(600, f.readLines().size) }
```
- [ ] Step 2: `gradle testDebugUnitTest` → 컴파일 실패(FAIL) 확인
- [ ] Step 3: 네 파일 구현
- [ ] Step 4: `gradle testDebugUnitTest` → 6개 PASS
- [ ] Step 5: Commit `기록·분석 로직과 테스트`

### Task 3: BLE 진단 연결

**Files:**
- Create: `.../Ble.kt`, `.../DescriptorQueue.kt`
- Modify: `.../MainActivity.kt`
- Test: `LogicTest.kt`에 `DescriptorQueue` 테스트 추가

**Interfaces:**
- Consumes: `LogBook`, `Hex`, `FrameGuess`, `JpegCatcher` (Task 2)
- Produces:
  - `class DescriptorQueue(private val write: (String) -> Boolean) { fun start(uuids: List<String>); fun onDone(uuid: String, ok: Boolean); val failed: List<String>; val finished: Boolean }` — 한 번에 하나만 쓰고, 콜백을 받아야 다음으로
  - `class Ble(ctx: Context, log: LogBook, onPhoto: (ByteArray) -> Unit)` — `fun bonded(): List<BluetoothDevice>`, `fun connect(addr: String)`(`connectGatt(..., TRANSPORT_LE)`, MTU 517 요청), `fun send(svc: String, chr: String, data: ByteArray)`, `fun disconnect()`; 연결되면 모든 서비스·특성·속성을 `log.note`로 남기고, NOTIFY/INDICATE 특성을 `DescriptorQueue`로 순서대로 켬; 모든 수신을 `log.add("수신", uuid, bytes)`, `JpegCatcher`로 사진이 완성되면 `onPhoto`

- [ ] Step 1: 테스트 추가 — `queueWritesOneAtATime`(start 3개 → write 1회 호출, onDone 후 2회째), `queueRecordsFailure`(onDone(ok=false) → failed에 포함, 다음 진행, 마지막 후 finished=true)
- [ ] Step 2: FAIL 확인 → Step 3: 구현 → Step 4: PASS 확인
- [ ] Step 5: MainActivity에 화면: 페어링된 기기 목록(이름·주소) → 선택해 연결, 상태 줄, 기록 창(recent), 명령 보내기 칸(서비스·특성 선택 + 헥스 입력, `Hex.parse` 실패 시 "잘못된 값"), 받은 사진 미리보기와 앱 폴더 저장
- [ ] Step 6: APK 빌드 후 실제 폰에서 수동 확인 목록(결과를 PROJECT.md에 적음): 연결 성공 / 서비스 목록 / 버튼 1·2·3번, 터치 1·2·3탭·밀기 때 들어오는 신호 / 사진 수신 여부 / 마이크 신호 여부
- [ ] Step 7: Commit `BLE 진단 연결 v0.1`

### Task 4: 터치(미디어 버튼) 수신 확인

**Files:**
- Create: `.../MediaKeys.kt`
- Modify: `.../MainActivity.kt`

**Interfaces:**
- Produces: `class MediaKeys(ctx: Context, log: LogBook) { fun start(); fun stop() }` — `MediaSession`을 활성화(무음 재생 상태)하고 `onMediaButtonEvent`의 키코드·눌림 횟수를 `log.note("미디어 버튼 …")`로 기록, 이벤트는 소비하지 않고 기록만

- [ ] Step 1: 구현, 화면에 "터치 듣기" 켜기/끄기와 안내 문구 "다른 앱에서 음악이 나오면 터치 신호는 그 앱으로 갑니다"
- [ ] Step 2: 수동 확인: 음악 끈 상태 1·2·3탭 → 기록됨 / 유튜브 뮤직 재생 중 → 기록 안 됨(정상). 결과를 PROJECT.md에
- [ ] Step 3: Commit `터치 미디어 버튼 기록`

### Task 5: 기록 공유, 기능 설명서, 분석 문서

**Files:**
- Create: `.../ManualActivity.kt` (VERSION = "0.1", SECTIONS: 연결하기 / 기록 보기 / 버튼·터치 시험 / 기록 공유 / HCI 로그 뜨는 법), `res/drawable/earphone.xml` (이어폰 그림, 오른쪽 버튼·카메라·터치 영역·마이크 표시)
- Create: `earphone/PROJECT.md` (glasses/PROJECT.md 형식: 환경·버튼(설명서)·BLE 구조·패킷·명령표·실패와 해결·버전·다음 목표, 빈 칸은 "미확인")
- Modify: `.../MainActivity.kt` (기록 파일 공유 버튼: FileProvider로 `text/plain` 공유, 설명서 버튼)

- [ ] Step 1: 구현
- [ ] Step 2: `gradle assembleDebug testDebugUnitTest` → 성공, 테스트 8개 PASS
- [ ] Step 3: 폰에서 공유 → Claude 채팅으로 기록 파일이 넘어오는지 확인
- [ ] Step 4: Commit 후 `git push -u origin earphone-dev` (main 아님) → Actions 성공, `earphone-apk` 브랜치에 APK 확인
