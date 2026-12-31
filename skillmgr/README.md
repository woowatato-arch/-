# 스킬 관리

> **상태: 완료 · 보관 (2026-12-31)** — 정식판 1.0. 앱과 "스킬 지금 확인"·"스킬 찾기" 작업은 그대로 쓸 수 있고, 새 기능 개발만 마침.

보유한 Claude 스킬 목록·업데이트 여부, 매주 인기 스킬 10개 추천(내 순위·설치 순위·추천 순위), 받기·업데이트 요청을 관리하는 앱.

- 웹앱: `web/index.html` (Claude 안에서는 슈퍼베이스 커넥터, 안드로이드 앱에서는 이메일 로그인으로 메인서버를 읽음)
- 안드로이드: `android/` WebView 래퍼 (지문으로 개발자 화면 열기, 복사)
- 데이터: 메인서버 woowatato-main `skills` 파티션 — owned(보유), weekly_picks(주간 추천), profile_scores(성향 점수), requests(요청), runs(실행 기록). 본인만 읽기, 앱은 요청만 쓰기
- 갱신: 정해진 시간 없음. 앱의 "지금 확인하기"를 누를 때만 Claude 작업(스킬 지금 확인)이 업데이트 확인·그 주 추천·요청 처리. 업데이트 여부는 사용자가 선택
- 찾기(v0.7): 추천 탭 검색창 → skills.searches에 요청 → Claude 작업 "스킬 찾기"가 찾아 skills.search_results에 저장(원본·라이선스 확인 여부 verified) → 앱이 불러와 확인된 것만 담기
- 빌드: `skillmgr-dev` 갈래에 올리면 APK가 `skillmgr-apk` 갈래에 보관됨. 릴리즈는 main일 때만. 정식판 주소: https://github.com/woowatato-arch/-/releases/download/skillmgr/skillmgr.apk
- 받기: "한 번에 받기" 문장으로 Claude가 파일을 보내면서 requests와 owned(보유 목록)를 함께 고침. 이미 저장본과 같으면 파일 없이 목록만 고침
