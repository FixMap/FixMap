package com.fixmap.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "web_push_subscription", indexes = @Index(name = "ix_web_push_account", columnList = "account_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WebPushSubscription {
    @Id
    @Column(length = 64)
    private String id;

    @Column(name = "account_id", nullable = false)
    private long accountId;

    @Column(nullable = false)
    private boolean administrator;

    @Column(nullable = false, length = 2048)
    private String endpoint;

    @Column(nullable = false, length = 90)
    private String p256dh;

    @Column(name = "auth_secret", nullable = false, length = 24)
    private String auth;

    public WebPushSubscription(String id, long accountId, boolean administrator, String endpoint, String p256dh, String auth) {
        this.id = id;
        this.accountId = accountId;
        this.administrator = administrator;
        this.endpoint = endpoint;
        this.p256dh = p256dh;
        this.auth = auth;
    }
}
