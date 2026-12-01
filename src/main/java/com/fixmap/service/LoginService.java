package com.fixmap.service;

import java.lang.ref.WeakReference;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fixmap.repository.AdminAccountRepository;
import com.fixmap.service.DataGsmClient.Tokens;
import com.fixmap.service.LoginException.Reason;

/**
 * DataGSM 로그인과 토큰 갱신.
 * refresh token은 계정·클라이언트마다 하나만 유효하고, 쓸 때마다 바뀌며, 지난 것을 다시 쓰면 폐기된다.
 * 그래서 같은 계정의 세션(PC, 휴대폰)은 Account 하나를 같이 쓰고, 갱신은 잠금 안에서 한 번만 한다.
 */
@Service
public class LoginService {

    /** 만료 직전의 토큰을 쓰지 않도록 이만큼 먼저 갱신한다. */
    private static final long SKEW_SECONDS = 60;
    /** DataGSM이 응답하지 않을 때 요청마다 기다리지 않도록 쉬는 시간 */
    private static final long BACKOFF_SECONDS = 10;

    private final DataGsmClient client;
    private final AdminAccountRepository adminAccounts;
    /** 세션이 모두 사라지면 Account도 사라지도록 약한 참조로 둔다. */
    private final ConcurrentHashMap<Long, WeakReference<Account>> accounts = new ConcurrentHashMap<>();

    public LoginService(DataGsmClient client, AdminAccountRepository adminAccounts) {
        this.client = client;
        this.adminAccounts = adminAccounts;
    }

    /**
     * 로그인한 계정의 토큰. 세션에 담지만 Serializable이 아니라서 Tomcat이 세션을 디스크에 저장할 때 빠진다
     * (토큰이 파일로 남지 않는다. 서버를 다시 켜면 다시 로그인한다).
     */
    public static final class Account {
        private Tokens tokens;
        private LoginUser user;
        /** 토큰은 새로 받았지만 사용자 정보를 아직 다시 읽지 못했다. */
        private boolean stale;
        private boolean dead;
        private Instant retryAt = Instant.MIN;

        private Account(Tokens tokens, LoginUser user) {
            this.tokens = tokens;
            this.user = user;
        }
    }

    /** 인가 code로 로그인한다. 쓸 수 없는 계정이면 FORBIDDEN */
    public Account login(String code, String codeVerifier) {
        Tokens tokens = client.exchange(code, codeVerifier);
        LoginUser user = toUser(client.userInfo(tokens.access()));
        accounts.values().removeIf(ref -> ref.get() == null);
        while (true) {
            WeakReference<Account> ref = accounts.get(user.id());
            Account existing = ref == null ? null : ref.get();
            if (existing != null) {
                synchronized (existing) {
                    if (!existing.dead) {
                        existing.tokens = tokens;
                        existing.user = user;
                        existing.stale = false;
                        existing.retryAt = Instant.MIN;
                        return existing;
                    }
                }
            }
            Account created = new Account(tokens, user);
            WeakReference<Account> next = new WeakReference<>(created);
            boolean stored = ref == null ? accounts.putIfAbsent(user.id(), next) == null
                    : accounts.replace(user.id(), ref, next);
            if (stored) {
                return created;
            }
        }
    }

    /**
     * 지금 로그인한 사람. access token이 만료됐으면 갱신하고 사용자 정보도 다시 읽는다.
     * 그래서 자퇴·졸업·권한 변경이 access token 수명(1시간) 안에 반영된다.
     */
    public LoginUser current(Account account) {
        synchronized (account) {
            if (account.dead) {
                throw LoginException.expired();
            }
            Instant now = Instant.now();
            boolean expired = !now.isBefore(account.tokens.expiresAt().minusSeconds(SKEW_SECONDS));
            if (!expired && !account.stale) {
                return account.user;
            }
            if (now.isBefore(account.retryAt)) {
                throw LoginException.unavailable();
            }
            try {
                if (expired) {
                    // 새 refresh token을 먼저 저장한다. 뒤의 userInfo가 실패해도 지난 토큰을 다시 쓰지 않는다.
                    account.tokens = client.refresh(account.tokens.refresh());
                    account.stale = true;
                }
                LoginUser user = toUser(client.userInfo(account.tokens.access()));
                if (user.id() != account.user.id()) {
                    throw LoginException.expired();
                }
                account.user = user;
                account.stale = false;
                return user;
            } catch (LoginException e) {
                if (e.getReason() == Reason.UNAVAILABLE) {
                    account.retryAt = Instant.now().plusSeconds(BACKOFF_SECONDS);
                } else {
                    account.dead = true;
                }
                throw e;
            }
        }
    }

    /** 역할. 따로 지정하지 않은 사람은 모두 USER다. */
    public enum Role {
        USER, ADMIN
    }

    /**
     * ADMIN은 행정실 선생님과 admin_account에 있는 계정, 나머지(다른 부서 선생님, 학생)는 모두 USER.
     * 요청마다 DB를 보므로 admin_account를 바꾸면 다시 로그인하지 않아도 바로 반영된다.
     */
    public Role roleOf(LoginUser user) {
        boolean admin = user.administration() || adminAccounts.existsByEmailIgnoreCase(user.email());
        return admin ? Role.ADMIN : Role.USER;
    }

    private LoginUser toUser(JsonNode info) {
        JsonNode id = info.path("id");
        String email = info.path("email").asText("").strip();
        if (!id.isIntegralNumber() || !id.canConvertToLong() || email.isEmpty()) {
            throw LoginException.unavailable();
        }
        String type = info.path("objectType").asText("");
        JsonNode person = info.path("STUDENT".equals(type) ? "student" : "teacher");
        boolean teacher = "TEACHER".equals(type) && person.isObject();
        // 졸업생과 자퇴생은 학생으로 보지 않는다.
        boolean student = "STUDENT".equals(type) && person.isObject()
                && !Set.of("GRADUATE", "WITHDRAWN").contains(person.path("role").asText(""));
        if (!"ACTIVE".equals(info.path("status").asText()) || !(teacher || student)) {
            throw new LoginException(Reason.FORBIDDEN, "재학생과 선생님만 사용할 수 있습니다.");
        }
        // 실명으로 신고하므로 이름을 모르는 채로 들여보내지 않는다.
        String name = person.path("name").asText("").strip();
        if (name.isEmpty()) {
            throw new LoginException(Reason.FORBIDDEN, "DataGSM에 이름이 등록된 계정만 사용할 수 있습니다.");
        }
        boolean administration = teacher && "ADMINISTRATION".equals(person.path("department").asText(""));
        return new LoginUser(id.asLong(), email, name, type, administration);
    }
}
