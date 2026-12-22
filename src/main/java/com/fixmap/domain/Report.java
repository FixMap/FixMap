package com.fixmap.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.hibernate.annotations.ColumnDefault;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 신고. 컬럼 이름은 db/schema.sql의 report 테이블과 같다.
 */
@Entity
@Table(name = "report")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Report {

    /** 등록할 때의 처리 상태(접수) */
    public static final String STATUS_RECEIVED = "RECEIVED";
    public static final String STATUS_PROGRESS = "PROGRESS";
    public static final String STATUS_DONE = "DONE";
    public static final String STATUS_HOLD = "HOLD";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "floor_id", nullable = false)
    private Long floorId;

    /** 핀이 들어간 교실 영역. 복도처럼 영역 밖이면 null */
    @Column(name = "place_id")
    private Long placeId;

    @Column(name = "category_id", nullable = false)
    private Long categoryId;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, length = 4000)
    private String content;

    /** 핀 좌표. 층 기준 0~1 비율 */
    @Column(name = "pos_x", nullable = false, precision = 5, scale = 4)
    private BigDecimal posX;

    @Column(name = "pos_y", nullable = false, precision = 5, scale = 4)
    private BigDecimal posY;

    /** 작성자 실명. 입력받지 않고 로그인한 계정의 이름을 저장한다. 로그인 도입 전의 신고는 null일 수 있다. */
    @Column(name = "reporter_name", length = 30)
    private String reporterName;

    @Column(name = "reporter_id")
    private Long reporterId;

    /** RECEIVED(접수), PROGRESS(처리 중), DONE(완료), HOLD(보류) */
    @Column(nullable = false, length = 10)
    private String status;

    /** 관리자가 상세를 열었으면 true. 안 읽은 신고를 목록에서 진하게 보여 주는 데 쓴다. */
    @ColumnDefault("0")
    @Column(name = "is_read", nullable = false)
    private boolean read;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 새 신고. 처리 상태는 항상 '접수'로 시작한다. */
    public static Report create(Long floorId, Long placeId, Long categoryId, String title, String content,
                                BigDecimal posX, BigDecimal posY, String reporterName, long reporterId) {
        Report report = new Report();
        report.floorId = floorId;
        report.placeId = placeId;
        report.categoryId = categoryId;
        report.title = title;
        report.content = content;
        report.posX = posX;
        report.posY = posY;
        report.reporterName = reporterName;
        report.reporterId = reporterId;
        report.status = STATUS_RECEIVED;
        return report;
    }

    /**
     * 처리 상태를 바꾼다. 값 검사는 부르는 쪽(서비스)이 한다.
     * 트랜잭션 안에서 조회한 엔티티에 부르면 변경 감지로 저장되고 updated_at은 @PreUpdate가 갱신한다.
     *
     * @return 상태가 실제로 바뀌었으면 true
     */
    public boolean changeStatus(String newStatus) {
        if (newStatus == null || newStatus.equals(status)) {
            return false;
        }
        status = newStatus;
        return true;
    }

    /** 신고자가 고치는 항목(제목, 내용, 고장 종류). 값 검사는 서비스가 한다. */
    public void edit(Long categoryId, String title, String content) {
        this.categoryId = categoryId;
        this.title = title;
        this.content = content;
    }

    /** 핀 위치를 옮긴다. 영역(place)은 서비스가 좌표로 다시 정해서 넘긴다. */
    public void moveTo(Long floorId, Long placeId, BigDecimal posX, BigDecimal posY) {
        this.floorId = floorId;
        this.placeId = placeId;
        this.posX = posX;
        this.posY = posY;
    }

    /** 로그인한 사람이 이 신고를 쓴 사람인가. 작성자가 기록되지 않은 기존 신고는 누구도 아니다. */
    public boolean isReportedBy(long userId) {
        return reporterId != null && reporterId == userId;
    }

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
