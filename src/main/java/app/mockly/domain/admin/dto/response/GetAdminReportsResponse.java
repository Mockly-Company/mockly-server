package app.mockly.domain.admin.dto.response;

import app.mockly.domain.auth.entity.User;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.MeetupReport;
import app.mockly.domain.meetup.entity.MeetupReportReason;
import app.mockly.domain.meetup.entity.MeetupReportStatus;
import app.mockly.global.common.PaginationInfo;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.data.domain.Page;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record GetAdminReportsResponse(
        List<ReportItem> reports,
        PaginationInfo pagination
) {
    /** @param reporterCounts 신고된 대상의 id마다 신고한 사람 수 */
    public static GetAdminReportsResponse of(Page<MeetupReport> page, Map<UUID, Long> reporterCounts) {
        List<ReportItem> reports = page.getContent().stream()
                .map(report -> ReportItem.of(report, reporterCounts.get(report.getTargetId())))
                .toList();
        return new GetAdminReportsResponse(reports, PaginationInfo.from(page));
    }

    public record ReportItem(
            String reportId,
            MeetupReportStatus status,
            MeetupReportReason reason,
            String detail,
            Instant reportedAt,
            String reporterUserId,
            long reporterCount,
            ReportedMeetup meetup,
            ReportedUser reportedUser
    ) {
        static ReportItem of(MeetupReport report, long reporterCount) {
            return new ReportItem(
                    report.getId().toString(),
                    report.getStatus(),
                    report.getReason(),
                    report.getDetail(),
                    report.getCreatedAt(),
                    report.getReporter().getId().toString(),
                    reporterCount,
                    ReportedMeetup.from(report.getMeetup()),
                    report.getReportedUser() != null ? ReportedUser.from(report) : null
            );
        }
    }

    public record ReportedMeetup(
            String meetupId,
            String title,
            String description,
            String hostUserId,
            @JsonProperty("isHidden") boolean isHidden,
            @JsonProperty("isCancelled") boolean isCancelled
    ) {
        static ReportedMeetup from(LocalInterviewMeetup meetup) {
            return new ReportedMeetup(
                    meetup.getId().toString(),
                    meetup.getTitle(),
                    meetup.getDescription(),
                    meetup.getHost().getId().toString(),
                    meetup.isHidden(),
                    meetup.isCancelled()
            );
        }
    }

    public record ReportedUser(
            String userId,
            String nickname,
            String message,
            @JsonProperty("isSuspended") boolean isSuspended
    ) {
        static ReportedUser from(MeetupReport report) {
            User user = report.getReportedUser();
            return new ReportedUser(
                    user.getId().toString(),
                    report.getReportedNickname(),
                    report.getReportedMessage(),
                    user.isLocalInterviewSuspended()
            );
        }
    }
}
