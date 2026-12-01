# DataGSM 로그인 (BE)

- 날짜: 2026-12-01
- 작성: Claude, 요청한 사람: user
- 영역: be
- 기능 ID: REPAIR-6
- 브랜치·PR: `feature/be-datagsm-login` (PR 번호는 GitHub 참고)

## 한 일

- DataGSM OAuth(Authorization Code + PKCE + client secret) 로그인, 토큰 갱신, 로그아웃
- 화면과 API 모두 로그인이 필요하다. 관리자 화면과 API는 행정실 선생님(`ADMINISTRATION`)과 `admin_account` 테이블의 계정만 연다(`ADMIN`, 나머지는 모두 `USER`). `admin.key` 방식은 지웠다.
- 신고에 작성자 실명(`reporter_name`)을 저장한다. 로그인한 이름을 쓰며 관리자 상세 응답(`reporterName`)에만 준다.
- 토큰은 서버 메모리에만 둔다. 같은 계정의 여러 기기는 토큰 하나를 같이 쓰고 갱신은 한 번만 한다.

## 바꾼 파일

- 새 파일: `controller/LoginController`, `config/LoginInterceptor`, `service/LoginService`, `DataGsmClient`, `LoginUser`, `LoginException`
- 새 파일: `domain/AdminAccount`, `repository/AdminAccountRepository`
- 고친 파일: `Report`, `ReportService`, `ReportApiController`, `AdminReportQueryService`, `db/schema.sql`(`admin_account` 추가)
- 삭제: `config/AdminAccessInterceptor`, `service/AdminAccess`
- 공유 파일: `WebConfig`(인터셉터), `WebAppInitializer`(세션 쿠키), `RootConfig`(`.env` 읽기), `.gitignore`, `db.properties.example`, `.env.example`(새 파일)

## 맞춘 문서

- Notion: 접근하지 못해 고치지 못했다.
- repo: `docs/URL_PLAN.md`

## 정한 것과 미정

- 요청받은 것: DataGSM 로그인, 학생과 선생님 모두, refresh token 처리, 조회에도 로그인 필요, 관리자는 행정실 선생님과 DB에 넣은 계정, 신고는 익명에서 실명으로
- 제안(팀 확인 필요): 주소(`/login`, `/login/callback`, `/logout`, `/api/me`), 졸업·자퇴생과 이름 없는 계정 거부, 로그인 유지 8시간
- 미정: 사용자 화면에도 작성자 이름을 보일지(지금은 관리자만)

## 확인한 방법

- `mvn clean compile` 통과
- 가짜 DataGSM 서버 + H2 + 임베디드 Tomcat 10.1로 HTTP 확인(권한, DB 관리자 추가·삭제, 실명 저장과 비노출, 주소 우회, state·PKCE, CSRF, 세션 교체, 동시 갱신, 갱신 실패와 복구, 폐기된 토큰, 로그아웃)
- 실제 DataGSM, Oracle, ngrok, JSP 화면에서는 확인하지 못했다.

## 남은 일, 다음에 할 일

- 각자 `.env`(`src/main/resources/`, `.env.example`을 복사)에 `CLIENT_ID`, `CLIENT_SECRET`을, `db.properties`에 `client_id`, `client_secret`(예시 그대로)과 `app.base-url`을 넣어야 한다. 없으면 로그인할 수 없다.
- 관리자로 쓸 계정은 Oracle에서 `INSERT INTO admin_account (email) VALUES ('...');` 뒤 `COMMIT;`. 실제 이메일은 repo에 적지 않는다.
- `ddl-auto`가 `update`가 아니면 `admin_account`를 직접 만들어야 한다.
- 서버가 여러 대면 토큰을 공유하지 못한다(지금은 한 대 기준).

## 요청 (다른 영역이나 담당자에게)

- FE: 이름 표시(`GET /api/me`)와 로그아웃 버튼(`<form method="post" action="/FixMap/logout">`). API가 401이면 로그인 안내
- FE: 관리자 상세에 작성자(`reporterName`, 예전 신고는 null) 표시, 신고 작성 화면에 이름이 저장된다는 안내
- FE: `src/test/ui`가 로그인 없이 API를 부른다면 확인 필요
- 팀장: `AGENTS.md`의 "MVP에 로그인 없음", "`/login`은 만들지 않는다", "`admin.key`" 문구
- 팀: Notion 기능 명세서, API 명세서, ERD(`admin_account`, `reporter_name`)

## 정정 (2026-12-01)

- DataGSM 문서와 달리 실제 토큰 서버는 form 요청을 읽지 못한다(`grant_type은 필수입니다` 400). 그래서 JSON으로 보낸다. 없는 client로 교환·갱신·userinfo를 불러 예상한 오류가 오는 것까지 확인했고, 실제 client로 로그인하는 것은 아직 확인하지 못했다.
- 로그인 진행 정보를 세션에 담는 방식 때문에 서버를 끌 때 세션 파일이 깨지던 문제를 고쳤다.
- JSP 화면(`/`, `/admin`)이 로그인 뒤 그려지는 것은 임베디드 Tomcat에서 확인했다(H2). Oracle, ngrok, 브라우저에서는 확인하지 못했다.

## 정정 2 (2026-12-01, 리뷰 반영)

- 로그인 뒤 `ADMIN`은 `/admin`, `USER`는 `/`로 보낸다. `to=admin`으로 들어온 `USER`는 `/admin`에서 권한 없음(403) 안내를 본다.
- 실제 DataGSM 로그인과 `/api/me`는 배포 서버에서, Oracle의 `admin_account` 자동 생성과 즉시 반영은 리뷰어가 확인했다. 실명 저장(Oracle), 실제 refresh, 행정실 선생님 계정은 아직 확인하지 못했다.
- Notion 기능 명세서에 로그인 뒤 이동 순서를 반영해야 한다.
