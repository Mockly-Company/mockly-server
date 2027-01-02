package app.mockly.domain.meetup.dto.response;

import app.mockly.domain.meetup.dto.MeetupPlace;
import app.mockly.domain.meetup.entity.*;
import app.mockly.domain.meetup.service.MeetupAddressLabelPolicy;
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
            Instant recruitDeadline,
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
        public MyMeetupItem {
            addressLabel = MeetupAddressLabelPolicy.publicLabel(addressLabel);
        }

        public static MyMeetupItem of(
                LocalInterviewMeetupParticipant participant,
                MeetupPlace place,
                int pendingApplicantCount
        ) {
            LocalInterviewMeetup meetup = participant.getMeetup();
            return new MyMeetupItem(
                    meetup.getId().toString(),
                    meetup.getTitle(),
                    meetup.getJobCategory(),
                    meetup.getJobRole(),
                    meetup.getInterviewType(),
                    meetup.getExperienceLevel(),
                    meetup.getStartsAt(),
                    meetup.getRecruitDeadline(),
                    null,
                    meetup.getCurrentParticipants(),
                    meetup.getMaxParticipants(),
                    place.placeName(),
                    meetup.getAddressLabel(),
                    place.latitude(),
                    place.longitude(),
                    participant.isHost() ? MeetupMemberRole.HOST : MeetupMemberRole.PARTICIPANT,
                    participant.getStatus(),
                    meetup.isCalledOff() ? 0 : pendingApplicantCount,
                    meetup.getEndsAt(),
                    meetup.isCalledOff()
            );
        }
    }
}
