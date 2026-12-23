# 스킬 관리

보유한 Claude 스킬 목록·업데이트 여부, 매주 인기 스킬 10개 추천(내 순위·설치 순위·추천 순위), 받기·업데이트 요청을 관리하는 앱.

- 웹앱: `web/index.html` (Claude 안에서는 슈퍼베이스 커넥터, 안드로이드 앱에서는 이메일 로그인으로 메인서버를 읽음)
- 안드로이드: `android/` WebView 래퍼 (지문으로 개발자 화면 열기, 복사)
- 데이터: 메인서버 woowatato-main `skills` 파티션 — owned(보유), weekly_picks(주간 추천), profile_scores(성향 점수), requests(요청), runs(실행 기록). 본인만 읽기, 앱은 요청만 쓰기
- 갱신: 매주 일요일 저녁 Claude 예약 작업이 보유 확인·추천 저장·요청 처리
- 빌드: `skillmgr-dev` 갈래에 올리면 APK가 `skillmgr-apk` 갈래에 보관됨. 릴리즈는 main일 때만
