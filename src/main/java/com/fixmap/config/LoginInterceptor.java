package com.fixmap.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.web.servlet.HandlerInterceptor;

import com.fixmap.controller.LoginController;
import com.fixmap.service.LoginException;
import com.fixmap.service.LoginService;
import com.fixmap.service.LoginUser;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;

/**
 * 로그인 확인. 화면은 /login으로 보내고 API는 401 {"message"}를 준다.
 * adminOnly면 관리자(행정실 선생님, admin_account)만 통과하고 나머지는 403이다.
 * 관리자 경로인지는 주소 문자열이 아니라 WebConfig의 경로 패턴으로 정한다.
 */
@RequiredArgsConstructor
public class LoginInterceptor implements HandlerInterceptor {

    private final LoginService loginService;
    private final boolean adminOnly;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        response.setHeader("Cache-Control", "no-store");
        boolean api = request.getRequestURI().startsWith(request.getContextPath() + "/api/");

        // 다른 사이트가 로그인 세션으로 쓰기 요청을 보내는 것(CSRF)을 막는다. SameSite=Lax 쿠키에 더한 확인이다.
        boolean read = "GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod());
        if (!read && LoginController.fromOtherSite(request.getHeader("Sec-Fetch-Site"))) {
            return reject(response, api, 403, "허용되지 않은 요청입니다.");
        }

        HttpSession session = request.getSession(false);
        LoginService.Account account = LoginController.account(session);
        if (account == null) {
            return requireLogin(request, response, api);
        }
        try {
            LoginUser user = loginService.current(account);
            if (adminOnly && loginService.roleOf(user) != LoginService.Role.ADMIN) {
                return reject(response, api, 403, "관리자 권한이 없습니다.");
            }
            request.setAttribute(LoginController.USER_ATTR, user);
            return true;
        } catch (LoginException e) {
            return switch (e.getReason()) {
                case UNAVAILABLE -> reject(response, api, 503, e.getMessage());
                case FORBIDDEN -> {
                    LoginController.clear(session);
                    yield reject(response, api, 403, e.getMessage());
                }
                case EXPIRED -> {
                    LoginController.clear(session);
                    yield requireLogin(request, response, api);
                }
            };
        }
    }

    private boolean requireLogin(HttpServletRequest request, HttpServletResponse response, boolean api)
            throws IOException {
        if (api) {
            return reject(response, true, 401, "로그인이 필요합니다. 새 탭에서 다시 로그인한 뒤 시도해 주세요.");
        }
        boolean admin = request.getRequestURI().startsWith(request.getContextPath() + "/admin");
        response.sendRedirect(request.getContextPath() + "/login" + (admin ? "?to=admin" : ""));
        return false;
    }

    private static boolean reject(HttpServletResponse response, boolean api, int status, String message)
            throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(api ? "application/json" : "text/html");
        response.getWriter().write(api ? "{\"message\":\"" + message + "\"}" : LoginController.page(message, ""));
        return false;
    }
}
