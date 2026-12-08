# 온누리 사용처 찾기

온누리상품권 가맹점 검색(내 주변·지역 지정, 업종·지류/온라인 구분) + 상품권 잔액·사용실적 관리 앱.

- `web/index.html` — 웹앱 원본 (claude.ai 아티팩트와 같은 코드)
- `android/` — WebView 래퍼 (GPS 위치, 파일 불러오기, 지도 앱 열기)
- `scripts/build_data.py` — 공공데이터포털에서 가맹점 현황 + 전국전통시장표준데이터(좌표)를 받아 `onnuri_data.json` 생성

`onnuri/**` 를 main 에 push 하면 Actions 가 데이터를 받아 APK 에 넣고 Releases 태그 `onnuri` 에 `onnuri.apk` 를 올립니다.
