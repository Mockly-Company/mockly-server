package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.dto.request.GetMeetupMarkersRequest;
import app.mockly.domain.meetup.dto.request.SearchMeetupClustersRequest;
import app.mockly.domain.meetup.dto.response.GetLocalInterviewMeetupsResponse;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse;
import app.mockly.domain.meetup.service.MeetupMapService;
import app.mockly.global.common.ApiResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/local-interview-meetups")
@RequiredArgsConstructor
public class MeetupMapController {

    private final MeetupMapService meetupMapService;

    // 요청 본문 검증에서 실패하는 경우에도 동일한 캐시 정책을 적용한다.
    @ModelAttribute
    void preventCaching(HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
    }

    @PostMapping("/markers")
    public ResponseEntity<ApiResponse<GetMeetupMarkersResponse>> markers(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody GetMeetupMarkersRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(meetupMapService.markers(userId, request)));
    }

    @PostMapping("/cluster-search")
    public ResponseEntity<ApiResponse<GetLocalInterviewMeetupsResponse>> clusterSearch(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody SearchMeetupClustersRequest request
    ) {
        return ResponseEntity.ok(ApiResponse.success(meetupMapService.clusterSearch(userId, request)));
    }
}
