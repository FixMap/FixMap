package com.fixmap.service;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.Security;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import org.apache.http.util.EntityUtils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.jose4j.lang.JoseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fixmap.domain.Report;
import com.fixmap.domain.WebPushSubscription;
import com.fixmap.repository.ReportRepository;
import com.fixmap.repository.WebPushSubscriptionRepository;

import nl.martijndwars.webpush.Encoding;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import nl.martijndwars.webpush.Utils;

@Service
public class WebPushService implements DisposableBean {
    private static final Logger log = LoggerFactory.getLogger(WebPushService.class);
    private static final Set<String> HOSTS = Set.of("fcm.googleapis.com", "updates.push.services.mozilla.com",
            "push.services.mozilla.com", "web.push.apple.com");

    private final WebPushSubscriptionRepository subscriptions;
    private final ReportRepository reports;
    private final String publicKey;
    private final PushService encoder;
    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    // shortcut: in-memory delivery queue for one school server; use a durable outbox when delivery retries are required.
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(128), task -> new Thread(task, "fixmap-web-push"));

    public WebPushService(WebPushSubscriptionRepository subscriptions, ReportRepository reports,
            @Value("${push.public-key:}") String publicKey, @Value("${push.private-key:}") String privateKey,
            @Value("${push.subject:}") String subject) {
        this.subscriptions = subscriptions;
        this.reports = reports;
        this.publicKey = publicKey.strip();
        if (publicKey.isBlank() && privateKey.isBlank() && subject.isBlank()) {
            encoder = null;
            return;
        }
        if (publicKey.isBlank() || privateKey.isBlank() || subject.isBlank()) {
            throw new IllegalArgumentException("Configure all three push properties to enable Web Push");
        }
        try {
            if (Security.getProvider("BC") == null) Security.addProvider(new BouncyCastleProvider());
            encoder = new PushService(this.publicKey, privateKey.strip(), subject.strip());
        } catch (GeneralSecurityException error) {
            throw new IllegalArgumentException("Invalid Web Push key configuration", error);
        }
    }

    public String publicKey() { return encoder == null ? null : publicKey; }

    public boolean enabled(String device, long accountId) {
        return deviceId(device) && subscriptions.existsByIdAndAccountId(device, accountId);
    }

    public void clearBrowser(String device) {
        if (deviceId(device)) subscriptions.deleteById(device);
    }

    public String subscribe(long accountId, boolean administrator, String endpoint, String p256dh, String auth) {
        checkEnabled();
        endpointUri(endpoint);
        try {
            if (p256dh == null || p256dh.length() > 90 || auth == null || auth.length() > 24
                    || Base64.getUrlDecoder().decode(p256dh).length != 65
                    || Base64.getUrlDecoder().decode(auth).length != 16) throw new IllegalArgumentException();
            Utils.loadPublicKey(p256dh);
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "브라우저 알림 키가 올바르지 않습니다");
        }
        String id = subscriptionId(endpoint);
        subscriptions.save(new WebPushSubscription(id, accountId, administrator, endpoint, p256dh, auth));
        return id;
    }

    public void unsubscribe(String device, long accountId) {
        if (deviceId(device)) subscriptions.deleteByIdAndAccountId(device, accountId);
    }

    private static boolean deviceId(String value) {
        return value != null && value.matches("[0-9a-f]{64}");
    }

    private void checkEnabled() {
        if (encoder == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "웹 알림이 설정되지 않았습니다");
    }

    private static String subscriptionId(String endpoint) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(endpoint.getBytes(UTF_8)));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException(error);
        }
    }

    static URI endpointUri(String endpoint) {
        try {
            if (endpoint != null && endpoint.length() <= 2048) {
                URI uri = URI.create(endpoint);
                String host = uri.getHost();
                if (host != null && "https".equalsIgnoreCase(uri.getScheme()) && uri.getUserInfo() == null
                        && uri.getFragment() == null && (uri.getPort() == -1 || uri.getPort() == 443)) {
                    host = host.toLowerCase(Locale.ROOT);
                    if (HOSTS.contains(host) || host.endsWith(".notify.windows.com")) return uri;
                }
            }
        } catch (IllegalArgumentException ignored) {
            // Invalid URI.
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "지원하는 브라우저의 알림 주소가 아닙니다");
    }

    @TransactionalEventListener
    public void afterCommit(ReportPushEvent event) {
        enqueue(() -> send(event.accountId(), event.payload()));
    }

    @Scheduled(cron = "0 0 9 * * *", zone = "Asia/Seoul")
    public void sendOverdueDigest() {
        enqueue(() -> {
            long count = reports.countByStatusNotAndCreatedAtBefore(Report.STATUS_DONE, LocalDateTime.now().minusHours(48));
            if (count > 0) send(null, new Payload("미처리 신고 요약", "접수 후 48시간이 지난 미완료 신고가 " + count + "건 있습니다.", "admin", "overdue"));
        });
    }

    private void enqueue(Runnable deliver) {
        if (encoder == null) return;
        try {
            worker.execute(() -> {
                try { deliver.run(); }
                catch (RuntimeException error) { log.warn("Web Push delivery job failed"); }
            });
        } catch (RejectedExecutionException error) {
            log.warn("Web Push queue is full or shutting down");
        }
    }

    private void send(Long accountId, Payload payload) {
        var recipients = accountId == null ? subscriptions.findByAdministratorTrue() : subscriptions.findByAccountId(accountId);
        for (WebPushSubscription subscription : recipients) {
            try {
                URI endpoint = endpointUri(subscription.getEndpoint());
                var request = prepareDelivery(endpoint, subscription, payload);
                int code = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                if (code == 404 || code == 410) subscriptions.deleteByEndpoint(subscription.getEndpoint());
                else if (code < 200 || code >= 300) log.warn("Web Push provider rejected a delivery with status {}", code);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception error) {
                log.warn("Web Push delivery failed ({})", error.getClass().getSimpleName());
            }
        }
    }

    HttpRequest prepareDelivery(URI endpoint, WebPushSubscription subscription, Payload payload)
            throws GeneralSecurityException, IOException, JoseException {
        Notification notification = new Notification(endpoint.toString(), subscription.getP256dh(),
                subscription.getAuth(), json.writeValueAsBytes(payload), 3600);
        var encoded = encoder.preparePost(notification, Encoding.AES128GCM);
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(10))
                .POST(HttpRequest.BodyPublishers.ofByteArray(EntityUtils.toByteArray(encoded.getEntity())));
        for (var header : encoded.getAllHeaders()) request.header(header.getName(), header.getValue());
        return request.build();
    }

    @Override
    public void destroy() {
        worker.shutdownNow();
        http.shutdownNow();
    }

    public record Payload(String title, String body, String path, String tag) {}
}
