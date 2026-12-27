package app.mockly.domain.meetup.entity;

import app.mockly.domain.auth.entity.User;
import app.mockly.global.common.BaseEntity;
import com.fasterxml.uuid.Generators;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

@Entity
@Table(
        name = "meetup_report",
        indexes = {
                @Index(name = "idx_meetup_report_status", columnList = "status, created_at"),
                @Index(name = "idx_meetup_report_meetup", columnList = "meetup_id"),
                @Index(name = "idx_meetup_report_reported_user", columnList = "reported_user_id")
        }
)
@Getter
@Builder(access = AccessLevel.PRIVATE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class MeetupReport extends BaseEntity {

    @Id
    @Column(columnDefinition = "UUID")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "meetup_id", nullable = false)
    private LocalInterviewMeetup meetup;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reporter_id", nullable = false)
    private User reporter;

    /** 모임 자체를 신고했으면 null */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reported_user_id")
    private User reportedUser;

    /** 신고된 때의 닉네임과 신청 메시지. 나중에 바꾸거나 탈퇴해도 무엇이 문제였는지 볼 수 있게 남긴다. */
    @Column(name = "reported_nickname")
    private String reportedNickname;

    @Column(name = "reported_message", length = 300)
    private String reportedMessage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MeetupReportReason reason;

    @Column(length = 500)
    private String detail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MeetupReportStatus status;

    @PrePersist
    public void generateId() {
        if (this.id == null) {
            this.id = Generators.timeBasedEpochGenerator().generate();
        }
    }

    /** 신고된 대상. 사람을 신고했으면 그 사람, 아니면 모임의 id */
    public UUID getTargetId() {
        return this.reportedUser != null ? this.reportedUser.getId() : this.meetup.getId();
    }

    public void updateStatus(MeetupReportStatus status) {
        this.status = status;
    }

    public static MeetupReport ofMeetup(
            LocalInterviewMeetup meetup, User reporter, MeetupReportReason reason, String detail) {
        return MeetupReport.builder()
                .meetup(meetup)
                .reporter(reporter)
                .reason(reason)
                .detail(detail)
                .status(MeetupReportStatus.RECEIVED)
                .build();
    }

    public static MeetupReport ofParticipant(
            LocalInterviewMeetupParticipant target, User reporter, MeetupReportReason reason, String detail) {
        return MeetupReport.builder()
                .meetup(target.getMeetup())
                .reporter(reporter)
                .reportedUser(target.getUser())
                .reportedNickname(target.getUser().getName())
                .reportedMessage(target.getMessage())
                .reason(reason)
                .detail(detail)
                .status(MeetupReportStatus.RECEIVED)
                .build();
    }
}
