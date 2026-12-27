package app.mockly.domain.meetup.dto.response;

import app.mockly.domain.meetup.dto.MeetupPlace;
import app.mockly.domain.meetup.entity.*;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

public record GetMyLocalInterviewMeetupsResponse(
        List<MyMeetupItem> meetups
) {
    public record MyMeetupItem(
            String meetupId,
            String title,
            MeetupJobCategory jobCategory,
            MeetupJobRole jobRole,
            MeetupInterviewType interviewType,
            MeetupExperienceLevel experienceLevel,
            Instant startsAt,
            Integer distanceMeters,
            int currentParticipants,
            int maxParticipants,
            String placeName,
            String addressLabel,
            double latitude,
            double longitude,
            MeetupMemberRole role,
            MeetupParticipationStatus myParticipationStatus,
            int pendingApplicantCount,
            Instant endsAt,
            @JsonProperty("isCancelled") boolean isCancelled
    ) {
        public static MyMeetupItem of(
                LocalInterviewMeetupParticipant participant,
                MeetupPlace place,
                int pendingApplicantCount
        ) {
            LocalInterviewMeetup meetup = participant.getMeetup();
            // 숨긴 모임이 목록에서 말없이 사라지면 약속 장소로 갈 수 있어 취소로 알린다.
            boolean isCancelled = meetup.isCancelled() || meetup.isHidden();
            return new MyMeetupItem(
                    meetup.getId().toString(),
                    meetup.getTitle(),
                    meetup.getJobCategory(),
                    meetup.getJobRole(),
                    meetup.getInterviewType(),
                    meetup.getExperienceLevel(),
                    meetup.getStartsAt(),
                    null,
                    meetup.getCurrentParticipants(),
                    meetup.getMaxParticipants(),
                    place.placeName(),
                    meetup.getAddressLabel(),
                    place.latitude(),
                    place.longitude(),
                    participant.isHost() ? MeetupMemberRole.HOST : MeetupMemberRole.PARTICIPANT,
                    participant.getStatus(),
                    isCancelled ? 0 : pendingApplicantCount,
                    meetup.getEndsAt(),
                    isCancelled
            );
        }
    }
}
