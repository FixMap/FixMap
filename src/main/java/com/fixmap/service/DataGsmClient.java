package com.fixmap.service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * DataGSM OAuth 서버 호출(https://docs.datagsm.kr/oauth).
 * 토큰과 client secret은 서버 밖으로 내보내지 않고 로그에도 남기지 않는다.
 */
@Component
public class DataGsmClient {

    private static final Logger log = LoggerFactory.getLogger(DataGsmClient.class);
    /** 계정 정보와 학생·선생님 구분에 필요한 만큼만 요청한다. */
    private static final String SCOPE = "datagsm:account_read datagsm:student_read";
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final ObjectMapper json = new ObjectMapper();
    private final String clientId;
    private final String clientSecret;
    private final String baseUrl;
    private final String authServer;
    private final String resourceServer;

    public DataGsmClient(
            @Value("${client_id:}") String clientId,
            @Value("${client_secret:}") String clientSecret,
            @Value("${app.base-url:}") String baseUrl,
            @Value("${datagsm.auth-server:https://oauth.authorization.datagsm.kr}") String authServer,
            @Value("${datagsm.resource-server:https://oauth.resource.datagsm.kr}") String resourceServer) {
        this.clientId = clientId.strip();
        this.clientSecret = clientSecret.strip();
        this.baseUrl = baseUrl.strip().replaceAll("/+$", "");
        this.authServer = authServer.strip();
        this.resourceServer = resourceServer.strip();
    }

    public record Tokens(String access, String refresh, Instant expiresAt) {
        /** 실수로 로그에 찍어도 토큰이 나오지 않게 한다. */
        @Override
        public String toString() {
            return "Tokens[expiresAt=" + expiresAt + "]";
        }
    }

    public boolean configured() {
        return !clientId.isEmpty() && !clientSecret.isEmpty() && !baseUrl.isEmpty();
    }

    public String authorizeUrl(String state, String codeChallenge) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("client_id", clientId);
        query.put("redirect_uri", redirectUri());
        query.put("response_type", "code");
        query.put("scope", SCOPE);
        query.put("state", state);
        query.put("code_challenge", codeChallenge);
        query.put("code_challenge_method", "S256");
        return authServer + "/v1/oauth/authorize?" + encode(query);
    }

    public Tokens exchange(String code, String codeVerifier) {
        Map<String, String> form = clientForm("authorization_code");
        form.put("code", code);
        form.put("redirect_uri", redirectUri());
        form.put("code_verifier", codeVerifier);
        return token(form);
    }

    public Tokens refresh(String refreshToken) {
        Map<String, String> form = clientForm("refresh_token");
        form.put("refresh_token", refreshToken);
        return token(form);
    }

    public JsonNode userInfo(String accessToken) {
        HttpResponse<String> response = send(HttpRequest.newBuilder(URI.create(resourceServer + "/userinfo"))
                .header("Authorization", "Bearer " + accessToken));
        return switch (response.statusCode()) {
            case 200 -> parse(response.body());
            case 401, 404 -> throw LoginException.expired();
            default -> throw unavailable("userinfo " + response.statusCode());
        };
    }

    /** DataGSM에 등록한 Redirect URI와 글자 하나까지 같아야 한다. */
    private String redirectUri() {
        return baseUrl + "/login/callback";
    }

    private Map<String, String> clientForm(String grantType) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", grantType);
        form.put("client_id", clientId);
        form.put("client_secret", clientSecret);
        return form;
    }

    /** 문서에는 form도 된다고 하지만 실제 서버는 form을 읽지 못해서(grant_type 누락 400, 2026-12-01 확인) JSON으로 보낸다. */
    private Tokens token(Map<String, String> form) {
        HttpResponse<String> response = send(HttpRequest.newBuilder(URI.create(authServer + "/v1/oauth/token"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.valueToTree(form).toString())));
        int status = response.statusCode();
        if (status == 404) {
            throw LoginException.expired();
        }
        JsonNode body = parse(response.body());
        if (status == 200) {
            String access = body.path("access_token").asText("");
            String refresh = body.path("refresh_token").asText("");
            if (access.isEmpty() || refresh.isEmpty()) {
                throw unavailable("token 응답에 토큰이 없음");
            }
            return new Tokens(access, refresh, Instant.now().plusSeconds(body.path("expires_in").asLong(3600)));
        }
        String error = body.path("error").asText("");
        if ("invalid_grant".equals(error)) {
            throw LoginException.expired();
        }
        throw unavailable("token " + status + " " + error);
    }

    private HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            return http.send(request.timeout(TIMEOUT).header("Accept", "application/json").build(),
                    HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw unavailable(e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable("interrupted");
        }
    }

    private JsonNode parse(String body) {
        try {
            return json.readTree(body);
        } catch (IOException e) {
            throw unavailable("JSON이 아닌 응답");
        }
    }

    private static LoginException unavailable(String cause) {
        log.warn("DataGSM 호출 실패: {}", cause);
        return LoginException.unavailable();
    }

    private static String encode(Map<String, String> values) {
        return values.entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8).replace("+", "%20"))
                .collect(Collectors.joining("&"));
    }
}
