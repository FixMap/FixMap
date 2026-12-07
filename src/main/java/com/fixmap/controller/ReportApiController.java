package com.fixmap.controller;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.fixmap.domain.Report;
import com.fixmap.domain.ReportFile;
import com.fixmap.service.AdminReportQueryService;
import com.fixmap.service.LoginService;
import com.fixmap.service.LoginUser;
import com.fixmap.service.ReportService;
import com.fixmap.service.ReportService.EditReport;
import com.fixmap.service.ReportService.NewReport;
import com.fixmap.service.ReportService.ReportView;
import com.fixmap.service.ReportService.StoredFile;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

/**
 * 신고 작성(REPAIR-1), 첨부 파일(REPAIR-2) JSON API. "이 층의 신고" 목록은 MapApiController의 /api/reports/map이 맡는다.
 * 주소는 docs/URL_PLAN.md, 등록 방식(multipart 한 번)은 Notion API 명세서를 따른다.
 */
@RestController
@RequiredArgsConstructor
public class ReportApiController {

    /** 날짜는 "2026-11-17T10:00:00" 문자열로 보낸다(관리자 API와 같은 형식). */
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private final ReportService reportService;
    private final AdminReportQueryService reportQueryService;
    private final LoginService loginService;

    private boolean isAdmin(LoginUser user) {
        return loginService.roleOf(user) == LoginService.Role.ADMIN;
    }

    /**
     * GET /api/reports/{id} : 신고 상세(내용, 첨부, 답글). 메인 오른쪽 영역에서 목록의 신고나 핀을 눌렀을 때 쓴다.
     * 응답은 관리자 상세에서 관리자용 항목(read)을 뺀 PublicDetail이고 읽음 처리는 하지 않는다.
     * /api/reports/map은 문자열 그대로 맞는 매핑이 먼저 선택되어 겹치지 않는다.
     */
    @GetMapping("/api/reports/{id}")
    public PublicDetail detail(@PathVariable("id") Long id,
                               @RequestAttribute(LoginController.USER_ATTR) LoginUser user) {
        return PublicDetail.from(reportQueryService.view(id), reportService.canEdit(id, user.id(), isAdmin(user)));
    }

    /**
     * PATCH /api/reports/{id} : 신고한 본인 또는 관리자가 제목, 내용, 고장 종류, 핀 위치, 첨부 사진을 고친다
     * (multipart/form-data, 신고 등록과 같은 방식). 200과 고친 신고 상세.
     * 위치(floorId, posX, posY)는 바꿀 때만 세 값을 함께 보내고, removeFileIds로 지울 사진을, files로 새 사진을 보낸다.
     * 작성자도 관리자도 아니면 403, 없는 신고는 404, 값이 올바르지 않으면 400.
     */
    @PatchMapping("/api/reports/{id}")
    public PublicDetail update(@PathVariable("id") Long id, @Validated @ModelAttribute EditReportRequest request,
                               @RequestPart(value = "files", required = false) List<MultipartFile> files,
                               @RequestAttribute(LoginController.USER_ATTR) LoginUser user) {
        reportService.update(id, user.id(), isAdmin(user), new EditReport(request.categoryId(), request.title(),
                request.content(), request.floorId(), request.posX(), request.posY(), request.removeFileIds()), files);
        return PublicDetail.from(reportQueryService.view(id), reportService.canEdit(id, user.id(), isAdmin(user)));
    }

    /** 신고 수정 요청(폼 필드). 제목, 내용, 고장 종류는 항상 보낸다. */
    public record EditReportRequest(
            @NotNull(message = "고장 종류를 선택해 주세요") Long categoryId,
            @NotBlank(message = "제목을 입력해 주세요")
            @Size(max = 100, message = "제목은 100자까지 입력할 수 있습니다") String title,
            @NotBlank(message = "내용을 입력해 주세요")
            @Size(max = 4000, message = "내용은 4000자까지 입력할 수 있습니다") String content,
            Long floorId,
            @DecimalMin(value = "0", message = "위치 좌표가 올바르지 않습니다")
            @DecimalMax(value = "1", message = "위치 좌표가 올바르지 않습니다") BigDecimal posX,
            @DecimalMin(value = "0", message = "위치 좌표가 올바르지 않습니다")
            @DecimalMax(value = "1", message = "위치 좌표가 올바르지 않습니다") BigDecimal posY,
            List<Long> removeFileIds) {
    }

    /** 사용자에게 보여 주는 신고 상세. 관리자용 항목은 여기에 넣지 않는다. editable은 로그인한 사람이 지금 고칠 수 있는지(작성자 본인이거나 관리자). */
    public record PublicDetail(Long id, String title, String content, Long categoryId, String category,
                               Long floorId, String building, String floor, Long placeId, String place,
                               BigDecimal posX, BigDecimal posY, String status, String createdAt,
                               List<AdminReportQueryService.FileInfo> files,
                               List<AdminReportQueryService.CommentInfo> comments, boolean editable) {

        static PublicDetail from(AdminReportQueryService.Detail d, boolean editable) {
            return new PublicDetail(d.id(), d.title(), d.content(), d.categoryId(), d.category(), d.floorId(),
                    d.building(), d.floor(), d.placeId(), d.place(), d.posX(), d.posY(), d.status(),
                    d.createdAt(), d.files(), d.comments(), editable);
        }
    }

    /** GET /api/categories : 고장 종류 목록 */
    @GetMapping("/api/categories")
    public List<CategoryResponse> categories() {
        return reportService.findCategories().stream()
                .map(c -> new CategoryResponse(c.getId(), c.getName()))
                .toList();
    }

    /**
     * POST /api/reports : 신고 등록(multipart/form-data). 글 항목과 첨부 파일(files, 0~5개)을 한 번에 받는다.
     * 작성자는 요청에서 받지 않고 로그인한 사람의 이름을 저장한다(다른 사람 이름으로 신고할 수 없다).
     * 필수 항목이 비거나 파일이 맞지 않으면 400, 성공하면 201과 등록된 신고.
     * consumes로 막으면 컨트롤러를 고르기 전에 415가 나가 {"message"} 대신 Tomcat HTML 오류가 되므로 두지 않았다.
     * multipart가 아닌 요청은 폼 값이 비어 400 {"message"}가 된다.
     */
    @PostMapping("/api/reports")
    @ResponseStatus(HttpStatus.CREATED)
    public ReportResponse create(@Validated @ModelAttribute CreateReportRequest request,
                                 @RequestPart(value = "files", required = false) List<MultipartFile> files,
                                 @RequestAttribute(LoginController.USER_ATTR) LoginUser user) {
        ReportView created = reportService.create(new NewReport(
                request.floorId(), request.categoryId(),
                request.title(), request.content(), request.posX(), request.posY(), user.name(), user.id()), files);
        return ReportResponse.of(created);
    }

    /** GET /api/files/{id} : 첨부 파일 보기(사진은 브라우저에서 바로 열린다). 없으면 404 */
    @GetMapping("/api/files/{id}")
    public ResponseEntity<Resource> download(@PathVariable("id") Long fileId) {
        StoredFile stored = reportService.loadFile(fileId);
        ReportFile file = stored.file();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.getContentType()))
                .contentLength(file.getFileSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(file.getOriginalName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new FileSystemResource(stored.path()));
    }

    /** 신고 등록 요청(폼 필드). 신고 위치는 층(floorId)과 핀 좌표(posX, posY, 0~1)이고 영역은 서버가 좌표로 정한다. */
    public record CreateReportRequest(
            @NotNull(message = "층을 선택해 주세요") Long floorId,
            @NotNull(message = "고장 종류를 선택해 주세요") Long categoryId,
            @NotBlank(message = "제목을 입력해 주세요")
            @Size(max = 100, message = "제목은 100자까지 입력할 수 있습니다") String title,
            @NotBlank(message = "내용을 입력해 주세요")
            @Size(max = 4000, message = "내용은 4000자까지 입력할 수 있습니다") String content,
            @NotNull(message = "지도에서 위치를 선택해 주세요")
            @DecimalMin(value = "0", message = "위치 좌표가 올바르지 않습니다")
            @DecimalMax(value = "1", message = "위치 좌표가 올바르지 않습니다") BigDecimal posX,
            @NotNull(message = "지도에서 위치를 선택해 주세요")
            @DecimalMin(value = "0", message = "위치 좌표가 올바르지 않습니다")
            @DecimalMax(value = "1", message = "위치 좌표가 올바르지 않습니다") BigDecimal posY) {
    }

    public record CategoryResponse(Long id, String name) {
    }

    /** 신고 1건: 작성한 항목 전부 + 처리 상태 + 첨부 파일 */
    public record ReportResponse(Long id, Long floorId, Long placeId, String placeName,
                                 Long categoryId, String categoryName, String title, String content,
                                 BigDecimal posX, BigDecimal posY, String status,
                                 String createdAt, List<FileResponse> files) {

        static ReportResponse of(ReportView view) {
            Report r = view.report();
            return new ReportResponse(r.getId(), r.getFloorId(), r.getPlaceId(), view.placeName(),
                    r.getCategoryId(), view.categoryName(), r.getTitle(), r.getContent(),
                    r.getPosX(), r.getPosY(), r.getStatus(), r.getCreatedAt().format(TIME),
                    view.files().stream().map(FileResponse::of).toList());
        }
    }

    /** 첨부 파일 정보. url로 파일을 연다(컨텍스트 경로 /FixMap은 화면에서 붙인다). */
    public record FileResponse(Long id, String name, String contentType, long size, String url) {

        static FileResponse of(ReportFile f) {
            return new FileResponse(f.getId(), f.getOriginalName(), f.getContentType(), f.getFileSize(),
                    "/api/files/" + f.getId());
        }
    }
}
