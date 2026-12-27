package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import app.mockly.domain.meetup.dto.request.CreateLocalInterviewMeetupRequest;
import app.mockly.domain.meetup.dto.request.CreateMeetupParticipantRequest;
import app.mockly.domain.meetup.dto.request.CreateMeetupReportRequest;
import app.mockly.domain.meetup.dto.request.UpdateMeetupParticipantStatusRequest;
import app.mockly.domain.meetup.dto.response.*;
import app.mockly.domain.meetup.entity.*;
import app.mockly.domain.meetup.service.LocalInterviewMeetupService;
import app.mockly.domain.meetup.service.MeetupParticipationService;
import app.mockly.domain.meetup.service.MeetupReportService;
import app.mockly.global.common.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/local-interview-meetups")
@RequiredArgsConstructor
public class LocalInterviewMeetupController {

    private final LocalInterviewMeetupService localInterviewMeetupService;
    private final MeetupParticipationService meetupParticipationService;
    private final MeetupReportService meetupReportService;

    @GetMapping
    public ResponseEntity<ApiResponse<GetLocalInterviewMeetupsResponse>> searchMeetups(
            @AuthenticationPrincipal UUID userId,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude,
            @RequestParam(required = false) Integer radiusMeters,
            @RequestParam(defaultValue = "DEVICE") MeetupSearchCenterType centerType,
            @RequestParam(required = false) Double swLat,
            @RequestParam(required = false) Double swLng,
            @RequestParam(required = false) Double neLat,
            @RequestParam(required = false) Double neLng,
            @RequestParam(required = false) MeetupJobCategory jobCategory,
            @RequestParam(required = false) MeetupJobRole jobRole,
            @RequestParam(required = false) MeetupInterviewType interviewType,
            @RequestParam(required = false) MeetupExperienceLevel experienceLevel,
            @RequestParam(required = false) MeetupSortType sort,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        MeetupSearchCriteria criteria = new MeetupSearchCriteria(
                latitude,
                longitude,
                radiusMeters,
                centerType,
                swLat,
                swLng,
                neLat,
                neLng,
                jobCategory,
                jobRole,
                interviewType,
                experienceLevel,
                sort,
                page,
                size
        );
        return ResponseEntity.ok(ApiResponse.success(localInterviewMeetupService.searchMeetups(userId, criteria)));
    }

    @GetMapping("/me")
    public ResponseEntity<ApiResponse<GetMyLocalInterviewMeetupsResponse>> getMyMeetups(
            @AuthenticationPrincipal UUID userId
    ) {
        return ResponseEntity.ok(ApiResponse.success(localInterviewMeetupService.getMyMeetups(userId)));
    }

    @GetMapping("/{meetupId}")
    public ResponseEntity<ApiResponse<GetLocalInterviewMeetupDetailResponse>> getMeetupDetail(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID meetupId,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                localInterviewMeetupService.getMeetupDetail(userId, meetupId, latitude, longitude)
        ));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<CreateLocalInterviewMeetupResponse>> createMeetup(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody CreateLocalInterviewMeetupRequest request
    ) {
        CreateLocalInterviewMeetupResponse response = localInterviewMeetupService.createMeetup(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response));
    }

    @DeleteMapping("/{meetupId}")
    public ResponseEntity<ApiResponse<Void>> cancelMeetup(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID meetupId
    ) {
        localInterviewMeetupService.cancelMeetup(userId, meetupId);
        return ResponseEntity.ok(ApiResponse.noContent());
    }

    @PostMapping("/{meetupId}/participants")
    public ResponseEntity<ApiResponse<Void>> joinMeetup(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID meetupId,
            @Valid @RequestBody(required = false) CreateMeetupParticipantRequest request
    ) {
        meetupParticipationService.joinMeetup(userId, meetupId, request);
        return ResponseEntity.ok(ApiResponse.noContent());
    }

    @DeleteMapping("/{meetupId}/participants/me")
    public ResponseEntity<ApiResponse<Void>> leaveMeetup(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID meetupId
    ) {
        meetupParticipationService.leaveMeetup(userId, meetupId);
        return ResponseEntity.ok(ApiResponse.noContent());
    }

    @GetMapping("/{meetupId}/participants")
    public ResponseEntity<ApiResponse<GetMeetupApplicantsResponse>> getMeetupApplicants(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID meetupId
    ) {
        return ResponseEntity.ok(ApiResponse.success(
                meetupParticipationService.getMeetupApplicants(userId, meetupId)
        ));
    }

    @PatchMapping("/{meetupId}/participants/{participantId}")
    public ResponseEntity<ApiResponse<Void>> reviewApplicant(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID meetupId,
            @PathVariable UUID participantId,
            @Valid @RequestBody UpdateMeetupParticipantStatusRequest request
    ) {
        meetupParticipationService.reviewApplicant(userId, meetupId, participantId, request);
        return ResponseEntity.ok(ApiResponse.noContent());
    }

    @PostMapping("/{meetupId}/reports")
    public ResponseEntity<ApiResponse<Void>> reportMeetup(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID meetupId,
            @Valid @RequestBody CreateMeetupReportRequest request
    ) {
        meetupReportService.report(userId, meetupId, request);
        return ResponseEntity.ok(ApiResponse.noContent());
    }
}
