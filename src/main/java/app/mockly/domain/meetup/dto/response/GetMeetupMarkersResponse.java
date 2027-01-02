package app.mockly.domain.meetup.dto.response;

import java.util.List;
import java.util.UUID;

public record GetMeetupMarkersResponse(
        long totalElements,
        boolean viewportDependent,
        List<Marker> markers,
        List<Cluster> clusters
) {
    public record Marker(UUID meetupId, double latitude, double longitude,
                         int currentParticipants, int maxParticipants) {}

    public record Cluster(String clusterId, double latitude, double longitude, int meetupCount) {}
}
