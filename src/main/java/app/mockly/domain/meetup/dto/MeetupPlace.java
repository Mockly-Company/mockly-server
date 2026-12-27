package app.mockly.domain.meetup.dto;

import app.mockly.domain.meetup.entity.LocalInterviewMeetup;

/** 보는 사람에게 보낼 장소. 정확한 장소와 어림한 위치가 섞이지 않게 여기서 한 번에 고른다. */
public record MeetupPlace(String placeName, String fullAddress, double latitude, double longitude) {

    public static MeetupPlace of(LocalInterviewMeetup meetup, boolean canViewExactPlace) {
        return canViewExactPlace
                ? new MeetupPlace(
                        meetup.getPlaceName(),
                        meetup.resolveConfirmedAddress(),
                        meetup.getLatitude(),
                        meetup.getLongitude())
                : new MeetupPlace(
                        null,
                        null,
                        meetup.getApproximateLatitude(),
                        meetup.getApproximateLongitude());
    }
}
