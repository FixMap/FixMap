package com.fixmap.service;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Security;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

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
    void selectsOneNotificationForEachRelevantSavedChange() {
        var report = Report.create(1L, 2L, 3L, "제목", "내용", BigDecimal.ZERO, BigDecimal.ZERO, "신고자", 12L);
        var statusNotification = ReportPushEvent.updated(7, report.getReporterId(), true, false);
        assertEquals(12L, statusNotification.accountId());
        assertEquals("?report=7", statusNotification.payload().path());
        assertEquals("신고 상태가 변경됐어요", statusNotification.payload().title());
        for (String status : new String[] {Report.STATUS_PROGRESS, Report.STATUS_HOLD, Report.STATUS_DONE, Report.STATUS_RECEIVED}) {
            assertEquals(statusNotification, ReportPushEvent.updated(7, report.getReporterId(), report.changeStatus(status), false));
            assertNull(ReportPushEvent.updated(7, report.getReporterId(), report.changeStatus(status), false));
        }
        assertEquals(statusNotification, ReportPushEvent.updated(7, 12L, true, true));
        assertEquals("관리자 답글이 등록됐어요", ReportPushEvent.updated(7, 12L, false, true).payload().title());
        assertNull(ReportPushEvent.updated(7, null, true, true));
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
