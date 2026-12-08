package com.fixmap.service;

import com.fixmap.service.WebPushService.Payload;

record ReportPushEvent(Long accountId, Payload payload) {
    static ReportPushEvent created(long id) {
        return new ReportPushEvent(null,
                new Payload("새 시설 신고", "확인할 새 신고가 등록됐어요.", "admin?report=" + id, "new-" + id));
    }

    static ReportPushEvent updated(long id, Long accountId, boolean statusChanged, boolean reply) {
        if (accountId == null || (!statusChanged && !reply)) return null;

        String title = statusChanged ? "신고 상태가 변경됐어요" : "관리자 답글이 등록됐어요";
        String body = statusChanged ? "FixMap에서 현재 처리 상태를 확인해 주세요." : "FixMap에서 새 답변을 확인해 주세요.";
        return new ReportPushEvent(accountId, new Payload(title, body, "?report=" + id, "report-" + id));
    }
}
