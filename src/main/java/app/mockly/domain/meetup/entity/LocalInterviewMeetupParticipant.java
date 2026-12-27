package app.mockly.domain.meetup.entity;

import app.mockly.domain.auth.entity.User;
import app.mockly.global.common.BaseEntity;
import com.fasterxml.uuid.Generators;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Entity
@Table(
        name = "local_interview_meetup_participant",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_meetup_participant_user", columnNames = {"meetup_id", "user_id"})
        },
        indexes = {
                @Index(name = "idx_meetup_participant_meetup_status", columnList = "meetup_id, status")
        }
)
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class LocalInterviewMeetupParticipant extends BaseEntity {

    @Id
    @Column(columnDefinition = "UUID")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "meetup_id", nullable = false)
    private LocalInterviewMeetup meetup;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "is_host", nullable = false)
    private boolean host;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MeetupParticipationStatus status;

    @Column(length = 300)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(name = "job_category", nullable = false, length = 30)
    private MeetupJobCategory jobCategory;

    @Enumerated(EnumType.STRING)
    @Column(name = "job_role", length = 30)
    private MeetupJobRole jobRole;

    @Column(name = "experience_years", nullable = false)
    private int experienceYears;

    @Enumerated(EnumType.STRING)
    @Column(name = "experience_level", nullable = false, length = 20)
    private MeetupExperienceLevel experienceLevel;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    /** 모임을 만들거나 신청한 때의 프로필. 직무는 개발자에게만 있다. */
    public record ProfileSnapshot(MeetupJobCategory jobCategory, MeetupJobRole jobRole, int experienceYears) {

        public MeetupExperienceLevel experienceLevel() {
            return MeetupExperienceLevel.fromExperienceYears(experienceYears);
        }

        /** 저장된 프로필이 비어 있거나 알 수 없는 값이면 empty. */
        public static Optional<ProfileSnapshot> from(User user) {
            Integer years = user.getExperienceYears();
            if (years == null) {
                return Optional.empty();
            }
            return MeetupJobCategory.from(user.getJobCategory())
                    .flatMap(category -> category.hasJobRole()
                            ? MeetupJobRole.from(user.getJobRole()).map(role -> new ProfileSnapshot(category, role, years))
                            : Optional.of(new ProfileSnapshot(category, null, years)));
        }
    }

    @PrePersist
    public void generateId() {
        if (this.id == null) {
            this.id = Generators.timeBasedEpochGenerator().generate();
        }
    }

    public static LocalInterviewMeetupParticipant createHost(
            LocalInterviewMeetup meetup,
            User hostUser,
            ProfileSnapshot profileSnapshot,
            Instant now
    ) {
        return LocalInterviewMeetupParticipant.builder()
                .meetup(meetup)
                .user(hostUser)
                .host(true)
                .status(MeetupParticipationStatus.APPROVED)
                .message(null)
                .jobCategory(profileSnapshot.jobCategory())
                .jobRole(profileSnapshot.jobRole())
                .experienceYears(profileSnapshot.experienceYears())
                .experienceLevel(profileSnapshot.experienceLevel())
                .appliedAt(now)
                .reviewedAt(now)
                .build();
    }

    public static LocalInterviewMeetupParticipant createApplicant(
            LocalInterviewMeetup meetup,
            User applicant,
            String message,
            ProfileSnapshot profileSnapshot,
            Instant now
    ) {
        return LocalInterviewMeetupParticipant.builder()
                .meetup(meetup)
                .user(applicant)
                .host(false)
                .status(MeetupParticipationStatus.PENDING)
                .message(message)
                .jobCategory(profileSnapshot.jobCategory())
                .jobRole(profileSnapshot.jobRole())
                .experienceYears(profileSnapshot.experienceYears())
                .experienceLevel(profileSnapshot.experienceLevel())
                .appliedAt(now)
                .build();
    }

    public void reapply(String message, ProfileSnapshot profileSnapshot, Instant now) {
        this.status = MeetupParticipationStatus.PENDING;
        this.message = message;
        this.jobCategory = profileSnapshot.jobCategory();
        this.jobRole = profileSnapshot.jobRole();
        this.experienceYears = profileSnapshot.experienceYears();
        this.experienceLevel = profileSnapshot.experienceLevel();
        this.appliedAt = now;
        this.reviewedAt = null;
    }

    public void approve(Instant now) {
        changeStatus(MeetupParticipationStatus.APPROVED, now);
        this.meetup.incrementParticipants();
    }

    public void reject(Instant now) {
        releaseSeat();
        changeStatus(MeetupParticipationStatus.REJECTED, now);
    }

    public void cancel(Instant now) {
        releaseSeat();
        changeStatus(MeetupParticipationStatus.CANCELLED, now);
    }

    private void releaseSeat() {
        if (this.status == MeetupParticipationStatus.APPROVED) {
            this.meetup.decrementParticipants();
        }
    }

    private void changeStatus(MeetupParticipationStatus status, Instant now) {
        this.status = status;
        this.reviewedAt = now;
    }
}
