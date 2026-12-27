package app.mockly.domain.meetup.dto.request;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateUserBlockRequest(
        @NotNull(message = "차단할 사람(participantId)은 필수입니다.")
        UUID participantId
) {
}
