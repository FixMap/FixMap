package com.fixmap.service;

import com.fixmap.domain.Report;
import com.fixmap.service.WebPushService.Payload;

record ReportPushEvent(Long accountId, Payload payload) {
    static ReportPushEvent created(long id) {
        return new ReportPushEvent(null,
                new Payload("새 시설 신고", "확인할 새 신고가 등록됐어요.", "admin?report=" + id, "new-" + id));
    }

    static ReportPushEvent updated(long id, Long accountId, String changedStatus, boolean reply, boolean reason) {
        if (accountId == null || (changedStatus == null && !reply)) return null;

        String title;
        String body;
        switch (changedStatus) {
            case null -> {
                title = "관리자 답글이 등록됐어요";
                body = "FixMap에서 새 답변을 확인해 주세요.";
            }
            case Report.STATUS_RECEIVED -> {
                title = "신고가 접수 상태로 돌아갔어요";
                body = "FixMap에서 접수된 신고를 확인해 주세요.";
            }
            case Report.STATUS_PROGRESS -> {
                title = "신고 처리가 시작됐어요";
                body = "FixMap에서 처리 진행 상황을 확인해 주세요.";
            }
            case Report.STATUS_HOLD -> {
                title = "신고가 보류됐어요";
                body = "FixMap에서 현재 처리 상태를 확인해 주세요.";
            }
            case Report.STATUS_DONE -> {
                title = "신고 처리가 완료됐어요";
                body = "FixMap에서 처리 결과를 확인해 주세요.";
            }
            default -> {
                title = "신고 상태가 변경됐어요";
                body = "FixMap에서 현재 처리 상태를 확인해 주세요.";
            }
        }
        if (changedStatus != null && (reply || reason)) {
            body += " 관리자 안내를 확인해 주세요.";
        }
        return new ReportPushEvent(accountId, new Payload(title, body, "?report=" + id, "report-" + id));
    }
}
