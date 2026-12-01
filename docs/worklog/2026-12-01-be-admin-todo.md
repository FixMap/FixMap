# 관리자 화면 모델에 "지금 처리할 일" 추가

- 날짜: 2026-12-01
- 작성: Claude, 요청: 소마고3
- 영역: be
- 기능 ID: REPAIR-10
- 브랜치·PR: `claude/project-thread-ktvnd9`, #번호는 PR을 올린 뒤 채움

## 한 일

- `/admin` 모델에 `todo`를 추가했다. 새 접수(안 읽은 신고), 오래 처리 중, 보류 다시 확인 세 칸이고, 칸마다 `total`과 `items`(자르지 않은 전체 목록)를 담는다.
- 오래 처리 중과 보류는 그 상태로 바뀐 지 3일(`STALE_DAYS`) 이상인 신고만 넣고 오래된 순으로 정렬한다. 바뀐 시각은 `status_history`에서 그 상태로 바뀐 마지막 `changed_at`이고, 기록이 없으면 접수 시각을 쓴다.
- 새 URL과 새 JSON API는 없다. 기존 `summary`와 목록 모델은 그대로 둔다.

## 바꾼 파일

- `service/AdminReportQueryService.java`: `Todo`, `TodoColumn`, `TodoItem` 레코드와 계산 추가, `ListResult`에 `todo` 추가
- `repository/StatusHistoryRepository.java`: 상태별 마지막 변경 시각 조회 `findLastChangedAt` 추가
- `controller/AdminPageController.java`: 모델에 `todo` 담기, 모델 이름 주석 갱신

## 맞춘 문서

- Notion: API 명세서에 "관리자 화면 모델: 지금 처리할 일" 섹션과 변경 기록 추가 (구현 전에 먼저 적음)
- repo: 없음

## 정한 것과 미정

- 정한 것: 칸 구성, 정렬 기준, 3일 기준(시안 기준 값, 상수 하나로 바꿀 수 있다)
- 미정: 3일 기준을 팀이 그대로 쓸지

## 확인한 방법

- `mvn compile` 통과.
- repository를 가짜로 바꾼 임시 코드로 `list()`를 불러 칸별 건수, 정렬, 일수, 기록 없는 신고의 접수 시각 기준, 3일 미만 제외를 확인했다(저장소에 넣지 않음).
- Oracle과 Eclipse에서는 확인하지 못했다. 새 JPQL(`StatusHistory` 그룹 조회)은 Oracle에서 실행해 보지 못했다.

## 남은 일, 다음에 할 일

- 화면(`admin.jsp`, CSS, JS)은 별도 FE PR에서 이 모델을 읽어 그린다. 이 PR만 먼저 합쳐도 화면은 그대로 동작한다.

## 요청 (다른 영역이나 담당자에게)

- FE: `todo.unread()`, `todo.progress()`, `todo.hold()`를 읽어 칸을 그린다. 항목 필드는 Notion API 명세서 참고.
