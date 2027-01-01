package app.mockly.domain.meetup.dto.response;

import app.mockly.domain.meetup.entity.*;
import app.mockly.domain.meetup.service.MeetupAddressLabelPolicy;

import java.time.Instant;
import java.util.List;

public record GetLocalInterviewMeetupsResponse(
        List<MeetupListItem> meetups,
        Pagination pagination
) {
    public record MeetupListItem(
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
            String addressLabel,
            double latitude,
            double longitude
    ) {
        public MeetupListItem {
            addressLabel = MeetupAddressLabelPolicy.publicLabel(addressLabel);
        }

        public static MeetupListItem from(LocalInterviewMeetup meetup, Integer distanceMeters) {
            return new MeetupListItem(
                    meetup.getId().toString(),
                    meetup.getTitle(),
                    meetup.getJobCategory(),
                    meetup.getJobRole(),
                    meetup.getInterviewType(),
                    meetup.getExperienceLevel(),
                    meetup.getStartsAt(),
                    meetup.getRecruitDeadline(),
                    distanceMeters,
                    meetup.getCurrentParticipants(),
                    meetup.getMaxParticipants(),
                    meetup.getAddressLabel(),
                    meetup.getApproximateLatitude(),
                    meetup.getApproximateLongitude()
            );
        }
    }

    public record Pagination(
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean hasNext
    ) {
    }
}
