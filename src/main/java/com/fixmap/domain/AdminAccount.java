package com.fixmap.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 행정실 선생님이 아니어도 관리자 화면을 열 수 있는 계정(개발·테스트용 등).
 * 화면에서 바꾸는 기능은 없고 DB에서 직접 넣고 뺀다. 실제 이메일은 data.sql에 적지 않는다(커밋되기 때문).
 */
@Entity
@Table(name = "admin_account")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminAccount {

    /** DataGSM 계정 이메일 */
    @Id
    @Column(nullable = false, length = 255)
    private String email;
}
