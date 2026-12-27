package app.mockly.domain.meetup.entity;

import app.mockly.domain.auth.entity.User;
import app.mockly.global.common.BaseEntity;
import com.fasterxml.uuid.Generators;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "local_interview_meetup",
        indexes = {
                @Index(name = "idx_meetup_approximate_lat_lng", columnList = "approximate_latitude, approximate_longitude"),
                @Index(name = "idx_meetup_starts_at", columnList = "starts_at"),
                @Index(name = "idx_meetup_host", columnList = "host_user_id, created_at")
        }
)
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LocalInterviewMeetup extends BaseEntity {

    @Id
    @Column(columnDefinition = "UUID")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "host_user_id", nullable = false)
    private User host;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "job_category", nullable = false, length = 30)
    private MeetupJobCategory jobCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "job_role", length = 30)
    private MeetupJobRole jobRole;

    @Enumerated(EnumType.STRING)
    @Column(name = "interview_type", nullable = false, length = 30)
    private MeetupInterviewType interviewType;

    @Enumerated(EnumType.STRING)
    @Column(name = "experience_level", nullable = false, length = 20)
    private MeetupExperienceLevel experienceLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "location_status", nullable = false, length = 30)
    private MeetupLocationStatus locationStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "meeting_type", nullable = false, length = 20)
    private MeetupMeetingType meetingType;

    @Column(name = "place_name", nullable = false, length = 120)
    private String placeName;

    @Column(name = "address_label", nullable = false, length = 200)
    private String addressLabel;

    @Column(name = "full_address", length = 300)
    private String fullAddress;

    @Column(nullable = false)
    private double latitude;

    @Column(nullable = false)
    private double longitude;

    /** 정확한 장소를 볼 수 없는 사람에게 보내는 점. 만들 때 한 번 정하고 바꾸지 않는다. */
    @Column(name = "approximate_latitude", nullable = false)
    private double approximateLatitude;

    @Column(name = "approximate_longitude", nullable = false)
    private double approximateLongitude;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(name = "recruit_deadline", nullable = false)
    private Instant recruitDeadline;

    @Column(name = "current_participants", nullable = false)
    private int currentParticipants;

    @Column(name = "max_participants", nullable = false)
    private int maxParticipants;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    /** 관리자가 숨긴 시각. 숨기지 않았으면 null */
    @Column(name = "hidden_at")
    private Instant hiddenAt;

    @PrePersist
    public void generateId() {
        if (this.id == null) {
            this.id = Generators.timeBasedEpochGenerator().generate();
        }
    }

    public boolean isFull() {
        return this.currentParticipants >= this.maxParticipants;
    }

    public boolean isHost(UUID userId) {
        return userId != null && this.host.getId().equals(userId);
    }

    public boolean isCancelled() {
        return this.cancelledAt != null;
    }

    public void cancel(Instant now) {
        this.cancelledAt = now;
    }

    public boolean isHidden() {
        return this.hiddenAt != null;
    }

    /** 취소됐거나 운영자가 숨겨 열리지 않는 모임인지. 방장과 참여자에게는 둘 다 취소된 모임으로 보인다. */
    public boolean isCalledOff() {
        return isCancelled() || isHidden();
    }

    public void hide(Instant now) {
        this.hiddenAt = now;
    }

    public void restore() {
        this.hiddenAt = null;
    }

    public boolean hasStarted(Instant now) {
        return !now.isBefore(this.startsAt);
    }

    public boolean isRecruitmentClosed(Instant now) {
        return !now.isBefore(this.recruitDeadline) || hasStarted(now);
    }

    /** 확정된 인원이 바뀔 때 참여 기록이 부른다. */
    void incrementParticipants() {
        this.currentParticipants += 1;
    }

    void decrementParticipants() {
        this.currentParticipants -= 1;
    }

    public String resolveConfirmedAddress() {
        if (this.fullAddress != null && !this.fullAddress.isBlank()) {
            return this.fullAddress;
        }
        return this.addressLabel;
    }
}
