package com.fixmap.service;

import lombok.Getter;

/** 로그인 또는 토큰 갱신 실패. 메시지는 화면에 보여도 되는 문장만 담는다. */
@Getter
public class LoginException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public enum Reason {
        /** 토큰이나 code가 더 이상 유효하지 않다. 다시 로그인해야 한다. */
        EXPIRED,
        /** 로그인은 됐지만 이 서비스를 쓸 수 없는 계정이다. */
        FORBIDDEN,
        /** DataGSM에 연결하지 못했거나 설정이 잘못됐다. 로그인 상태는 유지한다. */
        UNAVAILABLE
    }

    private final Reason reason;

    public LoginException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    static LoginException expired() {
        return new LoginException(Reason.EXPIRED, "로그인이 만료되었습니다. 다시 로그인해 주세요.");
    }

    static LoginException unavailable() {
        return new LoginException(Reason.UNAVAILABLE, "DataGSM에 연결하지 못했습니다. 잠시 뒤 다시 시도해 주세요.");
    }
}
