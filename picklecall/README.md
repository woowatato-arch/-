# 피클 호출 (picklecall)

지정이름을 부르면 앱을 실행하는 안드로이드 앱. 내 목소리에만 반응한다.

| 말 | 동작 |
|---|---|
| “피클” | 피클 앱 열기 |
| “피클 전화줘” | 피클 앱을 열고 ‘통화하기’ 버튼을 자동으로 누름 |

## 구성
- 화면: `web/index.html` (WebView, `PK` 브리지로 앱 기능 호출)
- 듣기: `ListenService` — 포그라운드 서비스, 화면이 꺼져도 마이크로 듣기
- 음성 인식: [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) (무료·오프라인, Apache 2.0)
  - Silero VAD로 사람 목소리 구간만 골라냄
  - 한국어 스트리밍 Zipformer(2024) + 지정이름 핫워드 가중치
- 내 목소리 확인: 3D-Speaker CAM++ 성문을 등록 목소리와 코사인 유사도로 비교
- 버튼 누르기: `TapService` 접근성 서비스 — ‘전화줘’ 직후 15초 동안만, 고른 앱 화면에서만 동작
- 음성 모델·sherpa-onnx 라이브러리는 GitHub Actions 빌드 때 내려받아 APK에 넣는다 (저장소에는 넣지 않음)

## 참고한 앱 5개
1. Google 어시스턴트·Gemini Voice Match → 여러 번 말해 목소리 등록
2. 삼성 빅스비 음성 호출 → 호출어 변경, 민감도, 응답음
3. Google 음성 액세스 → 화면 버튼 이름으로 자동 누르기
4. 박수·휘파람 폰 찾기 앱 → 화면 꺼져도 듣기, 절전, 테스트 버튼
5. Amazon Alexa 루틴 → 한 마디로 정해 둔 동작, 실행 기록

## 빌드
`picklecall-dev` 브랜치에 올리면 빌드만(Actions 아티팩트), `main`에 올리면 릴리즈 `picklecall`에 APK가 올라간다.
