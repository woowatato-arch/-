# 운행시간 기록 (hourmeter)

장비 운행시간계(아워미터) 숫자를 출근·퇴근 때 사진으로 기록하고, 하루 운행시간을 계산해 친구에게 보내는 앱.

- 웹앱 원본: `web/index.html` (한 파일, 기록은 휴대폰 localStorage)
- 안드로이드: `android/` (WebView 래퍼 + 카메라/공유)
- 빌드: `.github/workflows/hourmeter-apk.yml` → Releases `hourmeter` 태그의 `hourmeter.apk`
- 계산: 오늘 운행 = 오늘 퇴근 숫자 − 직전 퇴근 숫자 (기록 없는 날은 건너뜀, 첫 기록은 그날 출근 숫자)
- 사진 인식: 설정에 Gemini API 키를 넣으면 자동, 없으면 직접 입력. 가려진 앞자리는 직전 기록으로 채움
