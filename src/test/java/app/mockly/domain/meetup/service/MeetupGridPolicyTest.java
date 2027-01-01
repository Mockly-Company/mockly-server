package app.mockly.domain.meetup.service;

import app.mockly.domain.meetup.dto.request.MapBounds;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse.Cluster;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse.Marker;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class MeetupGridPolicyTest {

    private final MeetupGridPolicy policy = new MeetupGridPolicy();
    private final MapBounds east = new MapBounds(0.0, 0.0, 90.0, 180.0);

    @Test
    void thresholdIncludesIdenticalPointsUntilNPlusOne() {
        var points = IntStream.rangeClosed(1, 501).mapToObj(i -> point(i, 12)).toList();
        var pins = policy.aggregate(points.subList(0, 500), east, 24, 500, 1000);
        assertThat(pins.markers()).containsExactlyElementsOf(points.subList(0, 500));
        assertThat(pins.clusters()).isEmpty();
        var grouped = policy.aggregate(points, east, 24, 500, 1000);
        assertThat(grouped.viewportDependent()).isFalse();
        assertThat(grouped.markers()).isEmpty();
        assertThat(grouped.clusters()).containsExactly(new Cluster(MapTile.at(10, 12, 24).id(), 10, 12, 501));
    }

    @Test
    void decimalMidpointDoesNotOverrideIdTieBreak() {
        var result = policy.aggregate(List.of(point(2, 127.002), point(1, 127)), east, 10, 1, 2);
        assertThat(result.clusters().getFirst().longitude()).isEqualTo(127);
    }

    @Test
    void normalGroupingUsesNearestMemberAndIdTieBreakRegardlessOfViewport() {
        var points = List.of(point(3, -20), point(1, -10), point(2, 15));
        var result = policy.aggregate(points, east, 1, 1, 2);
        assertThat(result.viewportDependent()).isFalse();
        assertThat(result.markers()).containsExactly(points.getLast());
        assertThat(result.clusters()).containsExactly(new Cluster("v1:1:0:0", 10, -10, 2));
    }

    @Test
    void viewportGetsSplitFirstAndOtherChildrenRemainTogether() {
        var points = List.of(point(1, -120), point(2, -20), point(3, 20), point(4, 120));
        var result = policy.aggregate(points, east, 2, 1, 3);
        assertThat(result.viewportDependent()).isTrue();
        assertThat(result.totalElements()).isEqualTo(4);
        assertThat(result.markers()).containsExactlyInAnyOrder(points.get(2), points.get(3));
        assertThat(result.clusters()).containsExactly(new Cluster("v1:1:0:0", 10, -120, 2));

        var full = policy.aggregate(points, east, 2, 1, 4);
        assertThat(full.viewportDependent()).isFalse();
        assertThat(full.markers()).containsExactlyInAnyOrderElementsOf(points);
    }

    @Test
    void unsplittableParentUsesVisibleMemberEvenWhenOutsideMembersAreCloserToMean() {
        var points = List.of(point(1, -10), point(2, -11), point(3, 150));
        var result = policy.aggregate(points, east, 3, 1, 1);
        assertThat(result.clusters()).containsExactly(new Cluster("v1:0:0:0", 10, 150, 3));
        assertThat(result.markers()).isEmpty();
    }

    private Marker point(int id, double longitude) {
        return new Marker(new UUID(0, id), 10, longitude, 2, 4);
    }
}
