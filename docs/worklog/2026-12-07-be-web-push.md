# 신고 웹 푸시와 헤더 알림 설정

- 날짜: 2026-12-07
- 작성: Codex, KangLongE 요청
- 영역: fe / be / db
- 관련 기능 ID: REPAIR-1, REPAIR-4, REPAIR-5, REPAIR-6
- 브랜치: `feature/web-push`

## 한 일

- 사용자·관리자 헤더의 종 아이콘에서 현재 브라우저의 구독을 켜고 끕니다.
- 로그인 계정에 구독을 연결하고 신고 등록, 답글·상태 변경, 장기 미처리 신고 알림을 발송합니다.

## 바꾼 파일

- `src/main/webapp/WEB-INF/views/push-bell.jspf`, `src/main/webapp/static/push/`에 알림 UI와 서비스 워커를 추가했습니다.
- `WebPushController`, `WebPushService`, `db/web-push.sql`에 구독 API, 발송 처리, Oracle 스키마 변경을 추가했습니다.
- `pom.xml`에 푸시 메시지 암호화와 VAPID 인증을 위한 의존성을 추가했습니다.

## 맞춘 문서

- Notion: 웹 푸시 계약과 라이브러리 목록은 팀 검토 후 반영할 항목입니다.
- 저장소: `docs/URL_PLAN.md`에 API 제안을, `docs/WEB_PUSH.md`에 설정과 전달 조건을 기록했습니다.

## 정한 것과 미정

- 요청 범위: 사용자 신고 업데이트와 관리자 신규·장기 미처리 알림, 헤더에서 브라우저별 설정.
- 미정: 운영 VAPID 설정과 적용 시점.

## 확인한 방법

- 최신 `develop` 기준 Git 충돌 검사, Maven 테스트와 WAR 빌드.
- 이전 로컬 브라우저 검증에서 사용자·관리자 구독 전환, 좁은 화면, 권한 및 로그아웃 처리 확인.

## 남은 일, 다음에 할 일

- 운영 환경의 브라우저 실수신 확인.

## 요청

- 백엔드 담당자는 구독 API·Oracle 스키마·푸시 의존성을 검토해 주세요.
