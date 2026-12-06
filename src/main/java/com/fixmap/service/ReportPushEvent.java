package com.fixmap.service;

import com.fixmap.domain.Report;
import com.fixmap.service.WebPushService.Payload;

record ReportPushEvent(Long accountId, Payload payload) {
    static ReportPushEvent created(long id) {
        return new ReportPushEvent(null,
                new Payload("새 시설 신고", "확인할 새 신고가 등록됐어요.", "admin?report=" + id, "new-" + id));
    }

    static ReportPushEvent updated(long id, Long accountId, String changedStatus, boolean reply, boolean reason) {
        if (accountId == null) return null;
        String title;
        String body;
        if (Report.STATUS_DONE.equals(changedStatus)) {
            title = "신고 처리가 완료됐어요";
            body = reply ? "처리 결과와 관리자 답글을 확인해 주세요." : "FixMap에서 처리 결과를 확인해 주세요.";
        } else if (Report.STATUS_HOLD.equals(changedStatus) && (reply || reason)) {
            title = "신고가 보류됐어요";
            body = reply ? "FixMap에서 관리자 안내를 확인해 주세요." : "FixMap에서 현재 처리 상태를 확인해 주세요.";
        } else if (reply) {
            title = "관리자 답글이 등록됐어요";
            body = "FixMap에서 새 답변을 확인해 주세요.";
        } else return null;
        return new ReportPushEvent(accountId, new Payload(title, body, "?report=" + id, "report-" + id));
    }
}
