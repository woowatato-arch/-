# Shuō吧 중국어 회화

개인용 중국어 회화 반복학습 앱 (웹앱 + 안드로이드 APK). 프랑스어 앱 Répéteur의 메뉴 구조(오늘·연습·레슨·내 카드·설정)를 따랐어요.

- 콘텐츠: HSK 3.0(2025 개정) 1~3급 단어 332개, 상황별 회화 문장 199개, 상황 대화 16편, 문법 30과(연습 문제 150개). 모두 이 저장소에서 새로 쓴 내용이에요.
- 원본: `src/*.txt`(콘텐츠), `src/app.html·app.css·app.js·pinyin.js`(앱). `node scripts/build.js` 로 `web/index.html` 한 파일을 만들어요. 빌드할 때 모든 문장의 병음 음절 수와 한자 수가 맞는지 검사해요.
- 안드로이드: `android/` WebView 앱. 음성(TextToSpeech, 중국어 목소리 선택), 음성 인식(🎤), 매일 알림, 백업 저장을 `ShuobaAndroid` 브리지로 연결해요.
- 레벨테스트(v1.1): 회화·문법·단어 세 테스트, HSK 1급부터 급마다 4문제(3개 이상 맞히면 다음 급). 1~3급은 앱 콘텐츠에서, 4~6급은 `src/leveltest.txt`에서 출제해요. 종합 결과는 HSK·HSKK·CEFR(대략)·관광통역안내사(HSK 5급 이상) 기준으로 보여 줘요. 연습용 추정치예요.
- 전화중국어(v1.1): 정한 요일·시간에 전화처럼 알림(전체 화면·벨소리)이 오고, 받으면 AI '샤오린'과 끊을 때까지 중국어로 대화해요(SpeechRecognizer → Google Gemini API 무료 등급 → TextToSpeech). API 키는 사용자가 aistudio.google.com 에서 직접 받아 앱에 넣고, 휴대폰 localStorage에만 저장돼요(백업·저장소에 들어가지 않음).
- APK: `main`에 `huihua/**`가 바뀌어 push 되면 `.github/workflows/huihua-apk.yml`이 빌드해서 Releases `shuoba`에 `shuoba-chinese.apk`로 올려요.
  https://github.com/woowatato-arch/-/releases/download/shuoba/shuoba-chinese.apk

## 콘텐츠 형식
- `vocab.txt`: `한자|병음|뜻|HSK급|분류`
- `phrases.txt`: `## 주제|급` 다음 줄마다 `한자|병음|한국어`
- `dialogues.txt`: `## 제목|급|설명` 다음 줄마다 `A 또는 B|한자|병음|한국어`
- `grammar.txt`: `## 제목|급|분류`, 설명 `> …`, 예문 `E|한자|병음|한국어`, 문제 `Q|빈칸(＿) 문장|정답|오답1,오답2,오답3|해석`
