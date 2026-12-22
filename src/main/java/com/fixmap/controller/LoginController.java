package com.fixmap.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.fixmap.service.DataGsmClient;
import com.fixmap.service.LoginException;
import com.fixmap.service.LoginService;
import com.fixmap.service.LoginUser;
import com.fixmap.service.WebPushService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;

/**
 * DataGSM 로그인(Authorization Code + PKCE). 토큰은 서버에만 두고 브라우저에는 세션 쿠키만 준다.
 * 화면(JSP)은 FE 영역이라 안내 문구만 있는 최소한의 HTML을 직접 보낸다.
 */
@Controller
@RequiredArgsConstructor
public class LoginController {

    public static final String USER_ATTR = "fixmap.user";

    private static final String ACCOUNT = "fixmap.account";
    private static final String LOGIN_AT = "fixmap.loginAt";
    private static final String PENDING = "fixmap.pendingLogins";
    /** 로그인 유지 시간. DataGSM SSO와 같은 8시간이고, 쓰는 중이어도 지나면 다시 로그인한다. */
    private static final Duration MAX_LOGIN = Duration.ofHours(8);
    /** DataGSM이 로그인 화면을 열어 두는 시간 */
    private static final Duration PENDING_TTL = Duration.ofMinutes(10);
    /** 여러 탭에서 동시에 로그인할 수 있는 수 */
    private static final int MAX_PENDING = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DataGsmClient client;
    private final LoginService loginService;
    private final WebPushService push;

    private record Pending(String verifier, boolean admin, Instant createdAt) {
    }

    /**
     * 진행 중인 로그인. Map을 세션에 바로 담으면 Tomcat이 세션을 저장하다가 실패해 파일이 깨지므로
     * Serializable이 아닌 객체로 감싸 저장 대상에서 통째로 빠지게 한다.
     */
    private static final class PendingLogins {
        private final Map<String, Pending> byState = new LinkedHashMap<>();
    }

    /** GET /login : DataGSM 로그인으로 보낸다. 로그인 뒤 ADMIN은 /admin, USER는 /로 간다(to=admin이면 항상 /admin). */
    @GetMapping("/login")
    public ResponseEntity<String> login(@RequestParam(name = "to", required = false) String to,
                                        HttpServletRequest request) {
        if (!client.configured()) {
            return html(HttpStatus.SERVICE_UNAVAILABLE, "로그인 설정이 아직 되어 있지 않습니다.", "");
        }
        String state = random();
        String verifier = random();
        HttpSession session = request.getSession(true);
        synchronized (LoginController.class) {
            Map<String, Pending> pending = pending(session);
            while (pending.size() >= MAX_PENDING) {
                pending.remove(pending.keySet().iterator().next());
            }
            pending.put(state, new Pending(verifier, "admin".equals(to), Instant.now()));
        }
        return redirect(client.authorizeUrl(state, sha256(verifier)));
    }

    /** GET /login/callback : DataGSM이 돌려보내는 주소. state는 한 번만 쓸 수 있다. */
    @GetMapping("/login/callback")
    public ResponseEntity<String> callback(@RequestParam(name = "code", required = false) String code,
                                           @RequestParam(name = "state", required = false) String state,
                                           @RequestParam(name = "error", required = false) String error,
                                           HttpServletRequest request) {
        Pending login = take(request.getSession(false), state);
        if (login == null || login.createdAt().plus(PENDING_TTL).isBefore(Instant.now())) {
            return html(HttpStatus.BAD_REQUEST, "로그인 요청이 만료되었거나 올바르지 않습니다.", "");
        }
        if (error != null || code == null || code.isBlank()) {
            return html(HttpStatus.UNAUTHORIZED, "로그인이 취소되었습니다.", "");
        }
        try {
            LoginService.Account account = loginService.login(code, login.verifier());
            // 로그인 전의 세션 ID를 그대로 쓰지 않는다(세션 고정 공격 방지).
            HttpSession session = request.getSession(true);
            request.changeSessionId();
            session.setMaxInactiveInterval((int) MAX_LOGIN.toSeconds());
            session.setAttribute(LOGIN_AT, Instant.now());
            session.setAttribute(ACCOUNT, account);
            // 관리자는 어디로 들어왔든 관리자 화면으로 보낸다. USER가 /admin으로 들어왔다면 그대로 보내 권한 없음 안내를 보여 준다.
            boolean admin = login.admin()
                    || loginService.roleOf(loginService.current(account)) == LoginService.Role.ADMIN;
            return redirect(request.getContextPath() + (admin ? "/admin" : "/"));
        } catch (LoginException e) {
            HttpStatus status = switch (e.getReason()) {
                case EXPIRED -> HttpStatus.UNAUTHORIZED;
                case FORBIDDEN -> HttpStatus.FORBIDDEN;
                case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            };
            return html(status, e.getMessage(), "");
        }
    }

    /** GET /logout : 확인 버튼만 보여 준다. 링크나 이미지 주소로 로그아웃되지 않게 실제 처리는 POST에서 한다. */
    @GetMapping("/logout")
    public ResponseEntity<String> confirmLogout() {
        return html(HttpStatus.OK, "FixMap에서 로그아웃할까요?",
                "<form method=\"post\"><button>로그아웃</button></form>");
    }

    /** POST /logout : 이 브라우저의 로그인만 끝낸다. DataGSM 자체 로그인(SSO)은 남는다. */
    @PostMapping("/logout")
    public ResponseEntity<String> logout(@RequestHeader(name = "Sec-Fetch-Site", required = false) String site,
            @CookieValue(name = WebPushController.DEVICE_COOKIE, required = false) String device,
            HttpServletRequest request, HttpServletResponse response) {
        if (fromOtherSite(site)) {
            return html(HttpStatus.FORBIDDEN, "허용되지 않은 요청입니다.", "");
        }
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        try {
            push.clearBrowser(device);
            if (device != null) WebPushController.setDeviceCookie(request, response, "");
        } catch (DataAccessException error) {
            return html(HttpStatus.OK, "로그아웃했습니다. 알림 해제는 저장하지 못했습니다. 공용 기기라면 브라우저 설정에서 FixMap 알림을 꺼 주세요.", "");
        }
        return html(HttpStatus.OK,
                "로그아웃했습니다. 공용 컴퓨터라면 DataGSM에서도 로그아웃하거나 브라우저를 모두 닫아 주세요.", "");
    }

    /** GET /api/me : 로그인한 사람(화면에 이름을 보이거나 관리자 버튼을 감출 때) */
    @GetMapping("/api/me")
    @ResponseBody
    public MeResponse me(@RequestAttribute(USER_ATTR) LoginUser user) {
        return new MeResponse(user.name(), user.type(), loginService.roleOf(user));
    }

    public record MeResponse(String name, String type, LoginService.Role role) {
    }

    /** 세션의 로그인 계정. 로그인하지 않았거나 8시간이 지났으면 null */
    public static LoginService.Account account(HttpSession session) {
        if (session == null || !(session.getAttribute(LOGIN_AT) instanceof Instant at)
                || at.plus(MAX_LOGIN).isBefore(Instant.now())) {
            return null;
        }
        return session.getAttribute(ACCOUNT) instanceof LoginService.Account account ? account : null;
    }

    public static void clear(HttpSession session) {
        session.removeAttribute(ACCOUNT);
        session.removeAttribute(LOGIN_AT);
    }

    /** 브라우저가 붙이는 Sec-Fetch-Site 값이 다른 사이트에서 온 요청을 뜻하는지 */
    public static boolean fromOtherSite(String secFetchSite) {
        return "cross-site".equals(secFetchSite) || "same-site".equals(secFetchSite);
    }

    /** 안내 화면. message에는 코드에 적힌 문장만 넣는다(사용자 입력을 넣지 않는다). */
    public static String page(String message, String extra) {
        String home = ServletUriComponentsBuilder.fromCurrentContextPath().path("/").build().getPath();
        return "<!doctype html><html lang=\"ko\"><head><meta charset=\"UTF-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><title>FixMap</title></head>"
                + "<body><p>" + message + "</p>" + extra
                + "<p><a href=\"" + home + "\">FixMap으로 이동</a></p></body></html>";
    }

    private static ResponseEntity<String> html(HttpStatus status, String message, String extra) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8)).body(page(message, extra));
    }

    private static ResponseEntity<String> redirect(String url) {
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.LOCATION, url).header("Referrer-Policy", "no-referrer").build();
    }

    private static Pending take(HttpSession session, String state) {
        if (session == null || state == null) {
            return null;
        }
        synchronized (LoginController.class) {
            return pending(session).remove(state);
        }
    }

    private static Map<String, Pending> pending(HttpSession session) {
        if (session.getAttribute(PENDING) instanceof PendingLogins logins) {
            return logins.byState;
        }
        PendingLogins logins = new PendingLogins();
        session.setAttribute(PENDING, logins);
        return logins.byState;
    }

    private static String random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
