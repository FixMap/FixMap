package com.fixmap.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

class ReportEditTest {

    private Report report() {
        return Report.create(1L, null, 1L, "제목", "내용", BigDecimal.ZERO, BigDecimal.ZERO, "이름", 7L);
    }

    @Test
    void onlyReporterCanEdit() {
        Report report = report();
        assertTrue(report.isReportedBy(7L));
        assertFalse(report.isReportedBy(8L));
    }

    @Test
    void editableOnlyWhileReceived() {
        Report report = report();
        assertTrue(report.isEditableState());
        report.changeStatus(Report.STATUS_PROGRESS);
        assertFalse(report.isEditableState());
    }

    @Test
    void editChangesTitleContentCategory() {
        Report report = report();
        report.edit(3L, "새 제목", "새 내용");
        assertEquals(3L, report.getCategoryId());
        assertEquals("새 제목", report.getTitle());
        assertEquals("새 내용", report.getContent());
    }
}
