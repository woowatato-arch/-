# 올인원 뷰어 (docviewer)

PDF·워드·엑셀·파워포인트·한글 문서를 한 앱에서 여는 문서 뷰어. 웹앱 한 파일 + 안드로이드 WebView 래퍼.

## 기능
- **PDF**: 보기(이어서/한 장씩, 확대, 찾기), 편집(펜·형광펜·글자·서명·지우개·되돌리기), 페이지 관리(돌리기·지우기·순서·PDF 합치기) → 내 기기 / 보관함에 저장
- **보기**: docx(워드), xlsx·xls·xlsm·csv(시트 탭·수식 보기), pptx(발표 모드), hwp·hwpx(한글), doc·ppt(글자만), txt, jpg·png
- **보관함**: 메인서버(woowatato-main) `docviewer` 스키마 + 비공개 `docviewer` 버킷. 올리기·목록·찾기·정렬·형식 필터·즐겨찾기·이름 바꾸기·내려받기·휴지통·되살리기·영구 삭제
- **문서 형식 설정**: 형식 켜고 끄기, 추천 형식 바로 추가, 확장자+여는 방식 직접 추가 (로그인하면 서버에 함께 저장)
- 최근 문서(기기 안 IndexedDB), 야간 모드, 종이 배경, 읽기 모드, 다크 테마
- 안드로이드: 다른 앱에서 "올인원 뷰어로 열기", 다운로드/올인원 뷰어 폴더에 저장, 보내기(공유)

## 참고한 앱 (장점만)
Adobe Acrobat Reader(주석·서명), WPS Office(한 앱에서 모든 형식), Microsoft 365(최근 문서 홈·시트 탭), 폴라리스 오피스(한글·야간/종이 배경), 한컴오피스 Viewer(hwp/hwpx)

## 서버
- `docviewer.documents`: 문서 목록 (본인 행만, RLS)
- `docviewer.settings`: 사용자 형식·보기 설정
- 저장 버킷 `docviewer`(비공개, 파일당 50MB): `<사용자id>/<문서id>.<확장자>`

## 쓰는 라이브러리 (CDN, 필요할 때만 불러옴)
pdf.js 3.11.174, pdf-lib 1.17.1, SheetJS 0.18.5, JSZip 3.10.1, docx-preview 0.3.5, @ssabrojs/hwpxjs 0.4.0. 글상자 위주 한글 문서는 앱 자체 HWP 레코드 해석기로 글자·표를 보여 준다.

## 빌드
`main`에 `docviewer/**`가 올라가면 `.github/workflows/docviewer-apk.yml`이 APK를 만들어 Releases 태그 `docviewer`에 올린다.
공유 주소: https://github.com/woowatato-arch/-/releases/download/docviewer/docviewer.apk
