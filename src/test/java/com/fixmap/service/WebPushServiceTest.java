package com.fixmap.service;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Security;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.bouncycastle.jce.interfaces.ECPrivateKey;
import org.bouncycastle.jce.interfaces.ECPublicKey;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import com.fixmap.domain.Report;
import com.fixmap.domain.WebPushSubscription;

class WebPushServiceTest {
    private static final String ENDPOINT = "https://fcm.googleapis.com/fcm/send/test";

    @Test
    void sendsStatusSpecificNotificationForEveryActualChange() {
        var report = Report.create(1L, 2L, 3L, "제목", "내용", BigDecimal.ZERO, BigDecimal.ZERO, "신고자", 12L);
        for (var expected : List.of(
                Map.entry(Report.STATUS_PROGRESS, "신고 처리가 시작됐어요"),
                Map.entry(Report.STATUS_RECEIVED, "신고가 접수 상태로 돌아갔어요"),
                Map.entry(Report.STATUS_HOLD, "신고가 보류됐어요"),
                Map.entry(Report.STATUS_DONE, "신고 처리가 완료됐어요"))) {
            String status = expected.getKey();
            var notification = ReportPushEvent.updated(7, report.getReporterId(),
                    report.changeStatus(status) ? status : null, false, false);
            assertEquals(expected.getValue(), notification.payload().title());
            assertEquals(12L, notification.accountId());
            assertEquals("?report=7", notification.payload().path());
            assertEquals("report-7", notification.payload().tag());
            assertNull(ReportPushEvent.updated(7, report.getReporterId(),
                    report.changeStatus(status) ? status : null, false, false));
        }
    }

    @Test
    void keepsStatusTitleWhenReplyOrReasonAccompaniesStatusChange() {
        var plain = ReportPushEvent.updated(7, 12L, Report.STATUS_HOLD, false, false).payload();
        var withReply = ReportPushEvent.updated(7, 12L, Report.STATUS_HOLD, true, false).payload();
        var withReason = ReportPushEvent.updated(7, 12L, Report.STATUS_HOLD, false, true).payload();
        assertEquals(plain.title(), withReply.title());
        assertEquals(plain.body() + " 관리자 안내를 확인해 주세요.", withReply.body());
        assertEquals(withReply, withReason);
        assertEquals(withReply, ReportPushEvent.updated(7, 12L, Report.STATUS_HOLD, true, true).payload());
        assertEquals("관리자 답글이 등록됐어요", ReportPushEvent.updated(7, 12L, null, true, false).payload().title());
        assertNull(ReportPushEvent.updated(7, 12L, null, false, true));
        assertNull(ReportPushEvent.updated(7, null, Report.STATUS_HOLD, true, true));
        assertNull(ReportPushEvent.created(7).accountId());
    }

    @Test
    void checksBrowserEndpointsBeforeAnyOutboundRequest() {
        assertEquals(ENDPOINT, WebPushService.endpointUri(ENDPOINT).toString());
        for (String url : new String[] {"http://fcm.googleapis.com", "https://localhost",
                "https://fcm.googleapis.com.invalid/test", "https://fcm.googleapis.com:444/test",
                "https://user@fcm.googleapis.com/test", "https://fcm.googleapis.com/test#fragment"}) {
            assertThrows(ResponseStatusException.class, () -> WebPushService.endpointUri(url), url);
        }
    }

    @Test
    void buildsEncryptedVapidRequest() throws Exception {
        Security.addProvider(new BouncyCastleProvider());
        var generator = KeyPairGenerator.getInstance("EC", "BC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        var vapid = generator.generateKeyPair();
        var browser = generator.generateKeyPair();
        var auth = new byte[16];
        new SecureRandom().nextBytes(auth);
        var base64 = Base64.getUrlEncoder().withoutPadding();
        var service = new WebPushService(null, null, base64.encodeToString(((ECPublicKey) vapid.getPublic()).getQ().getEncoded(false)),
                base64.encodeToString(((ECPrivateKey) vapid.getPrivate()).getD().toByteArray()),
                "mailto:fixmap@example.test");
        try {
            var subscription = new WebPushSubscription("fixture", 7, false, ENDPOINT,
                    base64.encodeToString(((ECPublicKey) browser.getPublic()).getQ().getEncoded(false)), base64.encodeToString(auth));
            var request = service.prepareDelivery(WebPushService.endpointUri(ENDPOINT), subscription, ReportPushEvent.created(7).payload());
            assertEquals("POST", request.method());
            assertEquals("aes128gcm", request.headers().firstValue("Content-Encoding").orElseThrow());
            assertTrue(request.headers().firstValue("Authorization").orElseThrow().startsWith("vapid "));
            assertTrue(request.bodyPublisher().orElseThrow().contentLength() > 100);
        } finally {
            service.destroy();
        }
    }
}
