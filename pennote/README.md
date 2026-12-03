# 펜노트 — 마운자로·위고비 개인 투약 관리

- `web/index.html` : 웹앱 원본 (claude.ai 아티팩트로도 게시됨). 이 파일 하나만 고치면 됨
- `android/` : 웹앱을 담는 안드로이드 앱(WebView) + 투약 알림
- `pennote/` 아래를 고쳐 main에 push하면 GitHub Actions가 APK를 빌드해 Releases의 **펜노트 APK**(태그 `pennote`)에 `pennote.apk`로 올림
