package app.mockly.domain.admin.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateAdminMeetupRequest(
        @NotNull(message = "숨길지(hidden)는 필수입니다.")
        Boolean hidden,

        @Size(max = 500, message = "처리한 이유는 500자 이하여야 합니다.")
        String note
) {
}
