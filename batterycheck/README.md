# 배터리 건강검진

삼성폰 배터리를 자동으로 측정하고, 아이패드 배터리 성능 상태를 기록하는 앱.

- **지금**: 잔량·온도·전압·전류·충전 방식 (5초마다 갱신)
- **기록**: 잔량·온도 그래프 (앱을 켜 둔 동안 1분마다, 최근 4일), 소모·충전 속도
- **건강**: 10% 이상 충전 구간의 실제 충전량으로 용량 추정 → 건강도 %, 충전 사이클(안드로이드 14+), 시스템 판정
- **아이패드**: 설정 → 배터리 → 배터리 성능 상태의 최대 용량 %를 직접 기록, 추세로 80% 도달 시점 예측

구조: `web/index.html`(화면 전체) + `android/`(WebView 래퍼, `BatteryBridge`로 BatteryManager 값을 웹에 전달).
APK: https://github.com/woowatato-arch/-/releases/download/batterycheck/batterycheck.apk
