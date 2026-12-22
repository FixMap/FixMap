package com.fixmap.controller;

import java.time.Duration;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.fixmap.service.LoginService;
import com.fixmap.service.LoginUser;
import com.fixmap.service.WebPushService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
public class WebPushController {
    public static final String DEVICE_COOKIE = "FIXMAP_PUSH_DEVICE";
    private final WebPushService push;
    private final LoginService login;

    @GetMapping("/api/push/config")
    public Config config(@RequestAttribute(LoginController.USER_ATTR) LoginUser user,
                         @CookieValue(name = DEVICE_COOKIE, required = false) String device) {
        return new Config(push.publicKey(), push.enabled(device, user.id()));
    }

    @PutMapping(path = "/api/push/subscription", consumes = "application/json")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@RequestAttribute(LoginController.USER_ATTR) LoginUser user,
                       @CookieValue(name = DEVICE_COOKIE, required = false) String device,
                       @RequestBody Preference preference, HttpServletRequest request, HttpServletResponse response) {
        if (!preference.enabled()) {
            push.unsubscribe(device, user.id());
            setDeviceCookie(request, response, "");
            return;
        }
        if (preference.keys() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "브라우저 알림 키가 필요합니다");
        }
        boolean administrator = login.roleOf(user) == LoginService.Role.ADMIN;
        String current = push.subscribe(user.id(), administrator, preference.endpoint(),
                preference.keys().p256dh(), preference.keys().auth());
        if (!current.equals(device)) push.unsubscribe(device, user.id());
        setDeviceCookie(request, response, current);
    }

    static void setDeviceCookie(HttpServletRequest request, HttpServletResponse response, String id) {
        var cookie = ResponseCookie.from(DEVICE_COOKIE, id).httpOnly(true).secure(request.isSecure())
                .sameSite("Lax").path(request.getContextPath() + "/")
                .maxAge(id.isEmpty() ? Duration.ZERO : Duration.ofDays(365)).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    public record Config(String publicKey, boolean enabled) {}
    public record Keys(String p256dh, String auth) {}
    public record Preference(boolean enabled, String endpoint, Keys keys) {}
}
