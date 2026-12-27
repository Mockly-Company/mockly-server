package app.mockly.domain.admin.dto.request;

import app.mockly.domain.meetup.entity.MeetupReportStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateAdminReportRequest(
        @NotNull(message = "처리 상태(status)는 필수입니다.")
        MeetupReportStatus status,

        @Size(max = 500, message = "처리한 이유는 500자 이하여야 합니다.")
        String note
) {
}
