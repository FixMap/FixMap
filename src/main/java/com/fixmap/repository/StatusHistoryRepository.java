package com.fixmap.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.fixmap.domain.StatusHistory;

public interface StatusHistoryRepository extends JpaRepository<StatusHistory, Long> {

    void deleteByReportId(Long reportId);

    /**
     * 신고마다 해당 상태로 마지막에 바뀐 시각. 각 행은 [신고 id(Long), 바뀐 시각(LocalDateTime)].
     * "처리 중으로 며칠째인지"를 셀 때 쓴다.
     */
    @Query("select h.reportId, max(h.changedAt) from StatusHistory h where h.toStatus = :status group by h.reportId")
    List<Object[]> findLastChangedAt(@Param("status") String status);
}
