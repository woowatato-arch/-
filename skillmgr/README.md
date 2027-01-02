# 스킬 관리

> **상태: 완료 · 보관 (2026-12-31)** — 정식판 1.1 (2027-01-02): 예약 작업이 없어져 멈춘 단추와 저장 확인 오류를 고침. 그 전 정식판은 1.0.

보유한 Claude 스킬 목록·업데이트 여부, 매주 인기 스킬 10개 추천(내 순위·설치 순위·추천 순위), 받기·업데이트 요청을 관리하는 앱.

- 웹앱: `web/index.html` (Claude 안에서는 슈퍼베이스 커넥터, 안드로이드 앱에서는 이메일 로그인으로 메인서버를 읽음)
- 안드로이드: `android/` WebView 래퍼 (지문으로 개발자 화면 열기, 복사)
- 데이터: 메인서버 woowatato-main `skills` 파티션 — owned(보유), weekly_picks(주간 추천), profile_scores(성향 점수), requests(요청), runs(실행 기록). 본인만 읽기, 앱은 요청만 쓰기
- 갱신(v1.1): 정해진 시간도 예약 작업도 없음. "지금 확인하기"를 누르면 할 일이 모두 적힌 Claude 새 대화가 열리고, 끝나면 skills.runs에 남은 기록을 앱이 보고 결과를 불러옴
- 찾기(v1.1): 추천 탭 검색창 → skills.searches에 요청 → 할 일이 적힌 Claude 새 대화 → skills.search_results에 저장(원본·라이선스 확인 여부 verified) → 앱이 불러와 확인된 것만 담기
- 빌드: `skillmgr-dev` 갈래에 올리면 APK가 `skillmgr-apk` 갈래에 보관됨. 릴리즈는 main일 때만. 정식판 주소: https://github.com/woowatato-arch/-/releases/download/skillmgr/skillmgr.apk
- 받기(v1.1): "한 번에 받기" 문장으로 Claude가 파일을 보내고 requests만 sent로 바꿈. 보유 목록은 저장이 확인된 뒤에만 바뀜. 보낸 뒤 "지금 확인"이 끝나기 전은 "저장 확인 전", 끝났는데 저장돼 있지 않으면 "저장 안 됨"
