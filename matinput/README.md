# 자재투입관리

생산품목별 사용 자재(공급처·수량), 투입위치 사진, 투입간격을 관리하고 자재마다 타이머 알람을 울리는 앱.

- 웹앱: `web/index.html` (한 파일). 데이터는 휴대폰 안(IndexedDB)에만 저장한다.
- 안드로이드: `android/` — WebView 래퍼. 카메라·앨범, 알람 예약(AlarmManager + 알림)을 맡는다.
- 빌드: `.github/workflows/matinput.yml` → Releases 태그 `matinput`의 `matinput.apk`

## 화면
1. 홈: 생산품목 선택
2. 품목 시트: 자재 목록(공급처·수량·투입위치 사진·간격) + 자재별 타이머(시작·멈춤·투입·시각 수정)
3. 제품 등록·수정, 자재 등록·수정
4. 투입 기록, 설정

## 웹앱 ↔ 안드로이드 연결 (`window.MatAndroid`)
- `setAlarms(json)`: 작동 중인 타이머의 다음 투입 시각 목록 `[{key, at, title, body}]`을 넘기면 휴대폰 알람으로 예약
- `askPermission()`: 알림 권한 요청
