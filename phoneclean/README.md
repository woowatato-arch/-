# 폰 정리 도우미 (phoneclean)

삼성 갤럭시용 핸드폰 정리·보안 점검 앱. 웹앱 화면(`web/index.html`) + 안드로이드 WebView 래퍼(`android/`, 네이티브 브리지 `window.Clean`).

참고: Files by Google(정리 카드), SD Maid SE(삭제 전 확인), CCleaner(앱별 영향), Avast Cleanup(대시보드), Norton Cleaner(불필요/확인필요/숨은 캐시 3분류, APK·잔여 파일), Norton 360(기기 보안·Wi-Fi 점검·리포트).

## 기능
- 홈: 건강 점수, 저장공간 분류, 정리 리포트(30일)
- 정리: 설치 끝난 APK·썸네일 캐시·임시/로그·빈 폴더(자동 선택) / 큰 파일·중복·오래된 다운로드·스크린샷(직접 선택)
- 앱 관리: 안 쓰는 앱(30일+), 용량·캐시 순, 출처 불명 앱 → 앱 정보 화면·시스템 삭제창
- 보안: 잠금, 보안 패치, 개발자 옵션·USB 디버깅, Wi-Fi 암호화, 출처 불명·접근성·기기관리자·문자/통화기록 권한 앱, 루팅, 암호화

## 안전 원칙
- 보안 설정은 바꾸지 않고 설정 화면만 연다.
- 숨은 캐시는 접근성 자동 조작 대신 각 앱의 앱 정보 화면으로 이동.
- 삭제는 앱 안 확인창 후 진행, 사진·동영상은 시스템 휴지통(갤러리 30일 복원).
- 권한(모든 파일 접근, 사용 정보 접근)은 사용자가 설정 화면에서 직접 허용.

## 악성앱·해킹 검사 (v1.1)
- 검사 데이터: `phoneclean/sigs/build.py` → `signatures.json` (패키지명·서명 인증서 SHA-1·APK SHA-256)
  - stalkerware-indicators (AssoEchap, CC-BY 4.0)
  - MalwareBazaar 최근 안드로이드 APK 해시 — 저장소 비밀값 `MB_AUTH_KEY` 가 있을 때만, 매일 누적(최대 6만 개)
- 업데이트: `.github/workflows/phoneclean-sigs.yml` 이 매일 새벽 2:23(KST) 실행 → 릴리즈 `phoneclean-sigs` 자산 교체 (APK 재빌드 없음)
- 앱: 하루 한 번 자동으로 새 데이터를 받고, SHA-256 지문이 맞을 때만 교체. 인터넷이 안 되면 APK에 들어 있는 데이터로 검사.
- 검사: 데이터 대조 + 구글 Play 프로텍트(SafetyNet Verify Apps) + 출처 불명 앱의 위험 권한 조합. 앱 목록은 밖으로 보내지 않음.
