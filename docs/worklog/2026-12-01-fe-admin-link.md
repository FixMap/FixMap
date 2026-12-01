# 사용자 화면에 관리자 페이지로 가는 버튼

- 날짜: 2026-12-01
- 작성: Claude, 요청한 사람: user
- 영역: fe
- 기능 ID: REPAIR-6, REPAIR-7
- 브랜치·PR: `feature/fe-admin-link` (PR 번호는 GitHub 참고)

## 한 일

- 사용자 화면 헤더에 "관리자 페이지로 이동" 버튼을 넣었다. `GET /api/me`의 `role`이 `ADMIN`일 때만 보인다.

## 바꾼 파일

- `views/header.jspf`, `static/user/admin-link.js`(새 파일), `static/user/api.js`, `static/user/campus.css`
- `src/test/ui/develop-api.mjs`: 허용하는 API에 `/api/me` 추가

## 맞춘 문서

- Notion: 접근하지 못해 고치지 못했다.
- repo: `docs/URL_PLAN.md`(`/api/me`, 새 주소 없음)

## 정한 것과 미정

- 정한 것: 관리자에게만 버튼을 보인다(요청받음). 버튼을 숨기는 것은 보기용이고 권한은 서버가 확인한다.
- 미정: 없음

## 확인한 방법

- 가짜 DataGSM + H2 + 내장 Tomcat 10.1을 실제 브라우저(Edge, puppeteer)로 확인했다. 관리자에게 보임, 학생과 행정실이 아닌 선생님에게 숨김, `/api/me` 실패 시 숨김, 누르면 `/admin`, 320·390·1280px에서 가로 넘침 없음
- `develop-api.mjs`는 로그인이 생겨 그대로는 돌지 않아 실행하지 못했다.

## 남은 일, 다음에 할 일

- `develop-api.mjs`에 로그인 쿠키를 넣는 방법
- 실명 저장 안내 문구, 로그아웃 버튼, 관리자 상세의 작성자 표시

## 요청 (다른 영역이나 담당자에게)

- 팀: Notion 디자인, 기능 명세서에 버튼 반영
