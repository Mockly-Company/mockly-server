package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.dto.request.CreateUserBlockRequest;
import app.mockly.domain.meetup.dto.response.GetUserBlocksResponse;
import app.mockly.domain.meetup.service.UserBlockService;
import app.mockly.global.common.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/users/me/blocks")
@RequiredArgsConstructor
public class UserBlockController {

    private final UserBlockService userBlockService;

    @GetMapping
    public ResponseEntity<ApiResponse<GetUserBlocksResponse>> getBlocks(@AuthenticationPrincipal UUID userId) {
        return ResponseEntity.ok(ApiResponse.success(userBlockService.getBlocks(userId)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Void>> block(
            @AuthenticationPrincipal UUID userId,
            @Valid @RequestBody CreateUserBlockRequest request
    ) {
        userBlockService.block(userId, request);
        return ResponseEntity.ok(ApiResponse.noContent());
    }

    @DeleteMapping("/{blockId}")
    public ResponseEntity<ApiResponse<Void>> unblock(
            @AuthenticationPrincipal UUID userId,
            @PathVariable UUID blockId
    ) {
        userBlockService.unblock(userId, blockId);
        return ResponseEntity.ok(ApiResponse.noContent());
    }
}
