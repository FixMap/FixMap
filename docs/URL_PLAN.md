# URL 정리

2026-11-17에 팀장이 화면(page)마다 URL을 지정했다. 화면 시안은 Notion "디자인" 페이지(A, B, C, C-2)이고, 시안은 아직 팀 확정 전이다.
API의 요청·응답 형식은 Notion API 명세서(Backend 하위 페이지)가 기준이고, 이 문서는 주소만 모아 둔다. 기능 ID(`REPAIR-n`)는 Notion 기능 목록의 ID다.

표기: **지정**은 이 문서에서 정한 주소다. **구현됨**은 코드에 있다. **미정**은 주소나 방식이 아직 정해지지 않은 것이다.

## 화면(JSP) URL

화면은 두 개뿐이다. 신고 작성, 신고 목록, 관리자 상세는 별도 주소 없이 화면 안의 영역(패널)으로 처리한다.

| 화면 | URL | 기능 | 권한 | 비고 |
| --- | --- | --- | --- | --- |
| 메인(학교 지도) | `/` | REPAIR-7, 8, 1, 2 | 재학생, 선생님 | 컨트롤러 구현됨(JSP는 FE). 세 건물을 한 화면에 펼치고 층 탭으로 층을 바꾼다. 오른쪽 영역은 "이 층의 신고" 목록이고, 핀을 찍으면 같은 영역이 신고 작성으로 바뀐다. 선택한 층은 쿼리 `?level={층 번호}`로 받고, 없으면 기본 층을 보여 준다 |
| 관리자 신고 관리 | `/admin` | REPAIR-10, 3, 4, 5 | 관리자 | 컨트롤러 구현됨(JSP는 FE). 요약 타일, 신고 목록(검색·정렬·필터), 신고 상세 패널(답글, 상태 변경)을 한 화면에 둔다. 상단에 `/`로 가는 "사용자 사이트로 이동" 버튼. 관리자만 연다(아래 "로그인") |

관리자 목록의 검색·정렬·필터는 쿼리 문자열로 받는다: `/admin?q=형광등&status=RECEIVED&building=1&unread=true&sort=latest&page=1`

| 파라미터 | 의미 | 값 |
| --- | --- | --- |
| `q` | 키워드 검색 | 제목, 내용, 위치 |
| `status` | 처리 상태 | `RECEIVED`, `PROGRESS`, `HOLD`, `DONE` |
| `building` | 건물 | `building.id` |
| `unread` | 안 읽은 신고만 | `true` |
| `sort` | 정렬 | `latest`(최신순), `status`(상태순) |
| `page` | 페이지 번호 | 1부터 |

### 쓰지 않는 URL

| URL | 이유 |
| --- | --- |
| `/reports`, `/reports/{id}` | 유저 사이트의 신고 조회는 이번 범위에서 뺀다(2026-11-16 결정). 시간이 되면 나중에 추가 |
| `/reports/new` | 신고 작성은 메인 오른쪽 영역에서 한다 |
| `/admin/reports/{id}` | 관리자 상세는 같은 화면의 패널로 연다(패널 방식은 미정, 별도 페이지로 바꾸면 이 주소를 쓴다) |

## JSON API URL

화면은 JSP가 그리고, 지도·핀·목록·폼 전송처럼 화면을 새로 그리지 않는 부분만 API로 부른다. 관리자 API는 `/api/admin/` 아래에 둔다.

### 사용자

| 메서드 | URL | 용도 | 기능 | 상태 |
| --- | --- | --- | --- | --- |
| GET | `/api/buildings` | 건물과 층 목록 | REPAIR-7 | 구현됨 (PR #11, 병합 전). 건물 탭은 쓰지 않고 층 탭을 만드는 데 쓴다 |
| GET | `/api/floors/{id}/places` | 층의 영역(place) 목록 | REPAIR-7 | 구현됨 (PR #11, 병합 전) |
| GET | `/api/reports/map?level={층 번호}` | 세 건물의 같은 층 신고 목록(제목, 상태, 종류, 위치). 지도 핀과 오른쪽 "이 층의 신고"가 같이 쓴다 | REPAIR-7 | 구현됨 (PR #11) |
| GET | `/api/categories` | 고장 종류 목록 | REPAIR-1 | 구현됨 (PR #13). Notion에는 "나중에". 종류 목록(7개 제안)은 미정 |
| POST | `/api/reports` | 신고 등록. 글 항목과 첨부 파일(최대 5개)을 multipart 한 번에 보낸다 | REPAIR-1, 2 | 구현됨 (PR #13). 형식은 Notion API 명세서 |
| POST | `/api/reports/{id}/files` | 첨부 파일 따로 추가 | REPAIR-2 | 나중에 (Notion). 지금은 `POST /api/reports`에 함께 보낸다 |
| GET | `/api/reports/{id}` | 신고 상세(내용, 첨부, 답글). 메인 오른쪽 영역에서 목록의 신고나 핀을 눌렀을 때. 응답은 관리자 상세와 같고 읽음 처리는 하지 않는다 | REPAIR-8 | 구현됨 |
| GET | `/api/files/{id}` | 첨부 파일 보기 | REPAIR-2 | 구현됨 (PR #13). 신고 상세에서 쓰므로 로그인한 사람은 누구나 열 수 있다 |

### 관리자

| 메서드 | URL | 용도 | 기능 | 상태 |
| --- | --- | --- | --- | --- |
| GET | `/api/admin/reports` | 관리자 신고 목록 | REPAIR-3 | 만들지 않음. `/admin`을 요청하면 컨트롤러가 목록을 모델에 담아 JSP가 그린다 |
| GET | `/api/admin/reports/{id}` | 신고 상세(내용, 첨부, 핀 위치, 답글). 열면 서버가 읽음으로 바꾼다 | REPAIR-3 | 구현됨 |
| PATCH | `/api/admin/reports/{id}/read` | 읽음 처리 | REPAIR-3, 10 | 만들지 않음. 상세 조회가 읽음 처리를 겸한다 |
| PATCH | `/api/admin/reports/{id}` | 처리 저장(상태 변경 + 답글을 한 번에) | REPAIR-4, 5 | 구현됨 (PR #14) |
| DELETE | `/api/admin/reports/{id}` | 완료(`DONE`)된 신고 삭제(답글, 이력, 첨부 파일 포함). 완료가 아니면 400 | REPAIR-10 | 구현됨 |
| PATCH, DELETE | `/api/admin/reports/{id}/comments/{commentId}` | 답글 수정(`{ content }`), 삭제(204) | REPAIR-4 | 구현됨 |
| GET | `/api/admin/summary` | 요약 통계(안 읽은 신고, 상태별, 건물별 건수) | REPAIR-10 | 만들지 않음. `/admin`을 그릴 때 컨트롤러가 집계해 모델에 담는다 |

## 아직 정하지 않은 것

1. **관리자 상세를 패널로 할지 별도 페이지로 할지.** 패널이면 화면 URL은 `/admin` 하나다.
2. ~~관리자 보호 방식~~ DataGSM 로그인으로 관리자인지 확인한다(아래 "로그인").
3. ~~읽음 처리 방식과 DB 컬럼~~ 정했다: 상세를 열면 `report.is_read`가 1이 된다(`NUMBER(1)`, 기본 0).
4. **처리 상태에 "처리 중"을 넣을지**, 고장 종류 7개를 확정할지.
5. **첨부 파일 저장 위치와 제한.** 정해져야 `/api/files/{id}`의 동작을 정할 수 있다.
6. 정해지면 Notion 기능 명세서, API 명세서, `AGENTS.md`의 URL 문구를 함께 고친다.

## 로그인 (DataGSM, REPAIR-6)

주소는 제안이고 팀 확인이 필요하다.

| 메서드 | URL | 용도 |
| --- | --- | --- |
| GET | `/login` | DataGSM 로그인으로 이동. 로그인 뒤 `ADMIN`은 `/admin`, `USER`는 `/`로 간다(`?to=admin`이면 항상 `/admin`) |
| GET | `/login/callback` | DataGSM이 돌려보내는 주소(Redirect URI) |
| GET, POST | `/logout` | GET은 확인 버튼, POST가 로그아웃 |
| GET | `/api/me` | 로그인한 사람 `{ name, type, role }`. `type`은 `STUDENT`, `TEACHER`, `role`은 `USER`, `ADMIN` |

- 정적 파일과 로그인 주소 말고는 모두 로그인이 필요하다. 로그인하지 않으면 화면은 `/login`으로 가고 API는 401이다.
- `/admin`, `/admin/**`, `/api/admin/**`는 행정실 선생님(`department`가 `ADMINISTRATION`)과 `admin_account` 테이블의 계정만 연다. 나머지는 403이다.
- 신고의 작성자는 로그인한 사람의 이름이다(`report.reporter_name`). 관리자 상세 응답에만 `reporterName`으로 나가고 사용자 API에는 나가지 않는다.
- 졸업생, 자퇴생, 승인 전 계정은 로그인할 수 없다. DataGSM에 연결하지 못하면 503이다.
- API 오류는 모두 `{ "message": "..." }`다.

### 웹 푸시

| 메서드 | URL | 용도 |
| --- | --- | --- |
| GET | `/api/push/config` | 로그인 계정의 이 브라우저 구독 상태와 VAPID 공개키 |
| PUT | `/api/push/subscription` | 이 브라우저의 알림 켜기 또는 끄기. 수신 대상 계정과 관리자 여부는 서버 세션으로 결정 |

알림을 누르면 사용자 화면의 `/?report={신고 ID}` 또는 관리자 화면의 `/admin?report={신고 ID}`에서 상세를 엽니다. [웹 푸시 운영 안내](WEB_PUSH.md)
