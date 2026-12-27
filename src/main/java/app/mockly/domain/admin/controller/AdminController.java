package app.mockly.domain.admin.controller;

import app.mockly.domain.admin.dto.request.UpdateAdminMeetupRequest;
import app.mockly.domain.admin.dto.request.UpdateAdminReportRequest;
import app.mockly.domain.admin.dto.request.UpdateAdminUserRequest;
import app.mockly.domain.admin.dto.response.GetAdminReportsResponse;
import app.mockly.domain.admin.service.AdminModerationService;
import app.mockly.domain.meetup.entity.MeetupReportStatus;
import app.mockly.global.common.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** 관리자인지는 SecurityConfig가 /api/admin/** 전체에 대해 확인한다. */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminModerationService adminModerationService;

    @GetMapping("/reports")
    public ResponseEntity<ApiResponse<GetAdminReportsResponse>> getReports(
            @RequestParam(required = false) MeetupReportStatus status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(ApiResponse.success(adminModerationService.getReports(status, page, size)));
    }

    @PatchMapping("/reports/{reportId}")
    public ResponseEntity<ApiResponse<Void>> updateReport(
            @AuthenticationPrincipal UUID adminId,
            @PathVariable UUID reportId,
            @Valid @RequestBody UpdateAdminReportRequest request
    ) {
        adminModerationService.updateReport(adminId, reportId, request);
        return ResponseEntity.ok(ApiResponse.noContent());
    }

    @PatchMapping("/meetups/{meetupId}")
    public ResponseEntity<ApiResponse<Void>> updateMeetup(
            @AuthenticationPrincipal UUID adminId,
            @PathVariable UUID meetupId,
            @Valid @RequestBody UpdateAdminMeetupRequest request
    ) {
        adminModerationService.updateMeetup(adminId, meetupId, request);
        return ResponseEntity.ok(ApiResponse.noContent());
    }

    @PatchMapping("/users/{userId}")
    public ResponseEntity<ApiResponse<Void>> updateUser(
            @AuthenticationPrincipal UUID adminId,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateAdminUserRequest request
    ) {
        adminModerationService.updateUser(adminId, userId, request);
        return ResponseEntity.ok(ApiResponse.noContent());
    }
}
