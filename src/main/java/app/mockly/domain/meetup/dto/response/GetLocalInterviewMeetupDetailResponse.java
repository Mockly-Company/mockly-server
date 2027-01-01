package app.mockly.domain.meetup.dto.response;

import app.mockly.domain.meetup.entity.*;
import app.mockly.domain.meetup.service.MeetupAddressLabelPolicy;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

public record GetLocalInterviewMeetupDetailResponse(
        String meetupId,
        String title,
        String description,
        MeetupJobCategory jobCategory,
        MeetupJobRole jobRole,
        MeetupInterviewType interviewType,
        MeetupExperienceLevel experienceLevel,
        Instant startsAt,
        Instant endsAt,
        int currentParticipants,
        int maxParticipants,
        String addressLabel,
        String placeName,
        String fullAddress,
        Integer distanceMeters,
        double latitude,
        double longitude,
        List<ParticipantSummary> participantSummaries,
        @JsonProperty("isFull") boolean isFull,
        Instant createdAt,
        Instant recruitDeadline,
        MeetupParticipationStatus myParticipationStatus,
        boolean amIHost,
        @JsonProperty("isCancelled") boolean isCancelled
) {
    public GetLocalInterviewMeetupDetailResponse {
        addressLabel = MeetupAddressLabelPolicy.publicLabel(addressLabel);
    }

    public record ParticipantSummary(
            String participantId,
            String nickname,
            @JsonProperty("isHost") boolean isHost,
            MeetupJobCategory jobCategory,
            MeetupJobRole jobRole,
            int experienceYears,
            MeetupExperienceLevel experienceLevel
    ) {
        public static ParticipantSummary of(
                LocalInterviewMeetupParticipant participant,
                boolean canTarget,
                boolean canViewNickname
        ) {
            return new ParticipantSummary(
                    canTarget ? participant.getId().toString() : null,
                    canViewNickname ? participant.getUser().getName() : null,
                    participant.isHost(),
                    participant.getJobCategory(),
                    participant.getJobRole(),
                    participant.getExperienceYears(),
                    participant.getExperienceLevel()
            );
        }
    }
}
