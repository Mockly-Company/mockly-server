package app.mockly.domain.meetup.repository;

import app.mockly.domain.meetup.MeetupApiTestSupport;
import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse.Marker;
import app.mockly.domain.meetup.entity.*;
import app.mockly.domain.meetup.service.MapTile;
import app.mockly.domain.meetup.service.SpatialDistancePolicy;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static app.mockly.domain.meetup.repository.MeetupMapRepository.TileBounds.from;

class MeetupMapRepositoryTest extends MeetupApiTestSupport {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final MeetupSearchCriteria WORLD = new MeetupSearchCriteria(
            null, null, null, null, -90d, -180d, 90d, 180d,
            null, null, null, null, null, 1, 20);

    @Autowired MeetupMapRepository maps;
    @Autowired SpatialDistancePolicy spatial;
    @Autowired UserBlockRepository blocks;

    @Test
    void radiusProjectsAllPublicPointsAndPagesTheExactUnionByDistance() {
        var near = point(0, 0.001, 3);
        var far = point(0, -0.005, 2);
        var corner = point(0.008, 0.008, 1);
        var criteria = new MeetupSearchCriteria(0d, 0d, 1000, MeetupSearchCenterType.REGION,
                null, null, null, null, MeetupJobCategory.DEVELOPER, MeetupJobRole.BACKEND,
                MeetupInterviewType.TECHNICAL, MeetupExperienceLevel.JUNIOR, MeetupSortType.DISTANCE, 2, 1);
        var box = spatial.resolveAndValidate(criteria);
        var viewer = applicantUser.getId();

        assertThat(maps.points(viewer, NOW, criteria, box)).containsExactlyInAnyOrder(
                new Marker(near.getId(), 0, 0.001, 1, 4),
                new Marker(far.getId(), 0, -0.005, 1, 4));
        var page = maps.selected(viewer, NOW, criteria, box, List.of(from(MapTile.at(0, 0, 1))),
                List.of(near.getId(), far.getId(), far.getId(), corner.getId()));
        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).containsExactly(far);
    }

    @Test
    void tilesOwnWestAndNorthEdgesAndIncludeWorldExtremes() {
        var origin = point(0, 0, 1);
        var nw = point(90, -180, 2);
        var se = point(-90, 180, 3);
        point(0, -1, 4);
        point(1, 0, 5);
        var box = spatial.resolveAndValidate(WORLD);
        var viewer = applicantUser.getId();
        assertThat(maps.selected(viewer, NOW, WORLD, box, List.of(from(MapTile.at(90, -180, 1))), List.of())
                .getContent()).containsExactly(nw);
        assertThat(maps.selected(viewer, NOW, WORLD, box,
                List.of(from(MapTile.at(-90, 180, 1)), from(MapTile.at(90, -180, 2))), List.of())
                .getContent()).containsExactly(origin, nw, se);
    }

    @Test
    void explicitIdsAndPointsRecheckVisibilityIncludingApplicationException() {
        var applied = point(1, 1, 1);
        var blocked = point(1, 1, 2);
        var hidden = point(1, 1, 3);
        var cancelled = point(1, 1, 4);
        var started = point(1, 1, 0);
        hidden.hide(NOW);
        cancelled.cancel(NOW);
        for (var meetup : List.of(applied, hidden, cancelled, started)) {
            savePending(meetup, applicantUser);
        }
        blocks.save(UserBlock.create(hostUser, applicantUser, null, applied.getTitle()));
        var viewer = applicantUser.getId();
        var ids = List.of(applied.getId(), blocked.getId(), hidden.getId(), cancelled.getId(), started.getId());
        var box = spatial.resolveAndValidate(WORLD);
        assertThat(maps.points(viewer, NOW, WORLD, box)).extracting(Marker::meetupId).containsExactly(applied.getId());
        assertThat(maps.selected(viewer, NOW, WORLD, box, List.of(), ids).getContent()).containsExactly(applied);

        blocks.save(UserBlock.create(applicantUser, hostUser, null, applied.getTitle()));
        assertThat(maps.points(viewer, NOW, WORLD, box)).isEmpty();
        assertThat(maps.selected(viewer, NOW, WORLD, box, List.of(), ids).getContent()).isEmpty();
    }

    private LocalInterviewMeetup point(double publicLat, double lng, int seconds) {
        // saveMeetup offsets the public latitude north by 0.0027 degrees.
        return saveMeetup(hostUser, "지도 검색 테스트", publicLat - 0.0027, lng, NOW.plusSeconds(seconds), 4);
    }
}
