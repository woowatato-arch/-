# 음성일기장

말로 하면 글로 적히는 일기장. 웹앱(`web/index.html`) + 안드로이드 WebView 래퍼(`android/`).

## 기능
- 음성 받아쓰기(한국어): 계속 듣기, 문장 끝 마침표 자동
- 주변 소리 거르기: '내 목소리 등록'으로 내 목소리 크기를 재고, 그보다 작거나 주변 소음과 구별이 안 되는 말소리·인식 신뢰도가 낮은 말은 버림 (끔/보통/강하게)
- 날짜·요일 자동, 위치 기반 날씨(Open-Meteo)·동네 이름(BigDataCloud) 자동 표기
- 기분 5단계, 태그, 사진(한 편 10장, 1600px로 줄여 올림), 기분 달력, 연속 기록일, 'N년 전 오늘', 검색
- 일기 글꼴 6종 · 글자 크기 14~30px · 앱 화면 글자 3단계
- 지문(또는 화면 잠금)으로 앱 잠금, 잠금 중 최근 앱 화면 가림
- 홈 화면 위젯: 마이크 버튼 → 바로 말로 쓰기, '글로 쓰기'
- 저장: Supabase 메인서버(woowatato-main) `voicediary` 파티션 — `entries`, `settings` 표, 사진은 `diary-photos` 버킷(본인만 읽기·쓰기). 인터넷이 끊기면 기기에 두었다가 나중에 올림

## 빌드
`.github/workflows/voicediary-apk.yml` → Releases 태그 `voicediary` 의 `voicediary.apk`
