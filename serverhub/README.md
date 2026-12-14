# 메인서버 관리

Supabase 메인서버(woowatato-main) 하나 아래에 앱별 파티션(스키마)을 나란히 두고 관리하는 앱.

- `web/index.html` — 웹앱 원본 (claude.ai 아티팩트와 같은 파일)
  - claude.ai 안에서 열면 Supabase 커넥터로 접속
  - 휴대폰 APK에서는 관리자 이메일 로그인 → 서버 함수 `public.hub_*` 호출 (관리자 이메일만 허용)
- `android/` — WebView 래퍼, 화면은 전부 웹앱
- 빌드: `.github/workflows/serverhub-apk.yml` → Releases 태그 `serverhub`의 `serverhub.apk`

키는 공개용(publishable) 키만 들어 있어요. 관리 권한은 서버에서 확인해요.
