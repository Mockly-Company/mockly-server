package app.mockly.domain.meetup.dto.request;

import app.mockly.domain.meetup.entity.MeetupReportReason;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** @param participantId null이면 사람이 아니라 모임 자체를 신고한다. */
public record CreateMeetupReportRequest(
        UUID participantId,

        @NotNull(message = "신고 사유는 필수입니다.")
        MeetupReportReason reason,

        @Size(max = 500, message = "신고 설명은 500자 이하여야 합니다.")
        String detail
) {
}
