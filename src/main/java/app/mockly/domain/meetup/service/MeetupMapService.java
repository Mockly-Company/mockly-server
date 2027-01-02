package app.mockly.domain.meetup.service;

import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import app.mockly.domain.meetup.dto.request.GetMeetupMarkersRequest;
import app.mockly.domain.meetup.dto.request.SearchMeetupClustersRequest;
import app.mockly.domain.meetup.dto.response.GetLocalInterviewMeetupsResponse;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse;
import app.mockly.domain.meetup.entity.LocationUsagePurpose;
import app.mockly.domain.meetup.entity.LocationUsageRecord;
import app.mockly.domain.meetup.entity.MeetupSearchCenterType;
import app.mockly.domain.meetup.repository.LocationUsageRecordRepository;
import app.mockly.domain.meetup.repository.MeetupMapRepository;
import app.mockly.domain.meetup.repository.PostgresGridRepository;
import org.springframework.transaction.annotation.Isolation;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.REPEATABLE_READ) // DEVICE 기록 및 응답 내 동일 스냅샷
public class MeetupMapService {
    private static final int PIN_THRESHOLD = 500;
    private static final int ITEM_BUDGET = 1000;
    private static final int MAX_ZOOM = 22;
    private static final int LEVEL_OFFSET = 2;

    private final SpatialDistancePolicy spatial;
    private final MeetupGridPolicy grid;
    private final MeetupMapRepository repository;
    private final MeetupSearchPlan searchPlan;
    private final LocationUsageRecordRepository usage;
    private final PostgresGridRepository postgres;

    public GetMeetupMarkersResponse markers(UUID viewer, GetMeetupMarkersRequest request) {
        request.validate(ITEM_BUDGET, MAX_ZOOM);
        var criteria = request.criteria();
        var box = prepare(viewer, criteria);
        var now = Instant.now();
        searchPlan.apply();
        if (searchPlan.isPostgres()) {
            var probe = repository.probe(viewer, now, criteria, box, PIN_THRESHOLD + 1);
            if (probe.size() <= PIN_THRESHOLD) {
                return new GetMeetupMarkersResponse(probe.size(), false, probe, java.util.List.of());
            }
            return postgres.aggregate(viewer, now, criteria, box, request.viewportBounds(),
                    request.zoomLevel() + LEVEL_OFFSET, ITEM_BUDGET);
        }
        var points = repository.points(viewer, now, criteria, box);
        return grid.aggregate(points, request.viewportBounds(), request.zoomLevel() + LEVEL_OFFSET,
                PIN_THRESHOLD, ITEM_BUDGET);
    }

    public GetLocalInterviewMeetupsResponse clusterSearch(UUID viewer, SearchMeetupClustersRequest request) {
        request.validate(ITEM_BUDGET, MAX_ZOOM);
        var criteria = request.criteria();
        var box = prepare(viewer, criteria);
        var tiles = request.clusterIds().stream().distinct().map(MapTile::parse).toList();
        var bounds = searchPlan.isPostgres() ? postgres.bounds(tiles)
                : tiles.stream().map(MeetupMapRepository.TileBounds::from).toList();
        var page = repository.selected(viewer, Instant.now(), criteria, box, bounds,
                request.meetupIds().stream().distinct().toList());
        var rows = page.getContent().stream().map(meetup -> {
            Integer meters = box.radiusMode() ? spatial.calculateDistanceMeters(
                    box.originLat(), box.originLng(), meetup.getApproximateLatitude(),
                    meetup.getApproximateLongitude()) : null;
            return GetLocalInterviewMeetupsResponse.MeetupListItem.from(meetup, meters);
        }).toList();
        return new GetLocalInterviewMeetupsResponse(rows, new GetLocalInterviewMeetupsResponse.Pagination(
                criteria.page(), criteria.size(), page.getTotalElements(), page.getTotalPages(), page.hasNext()));
    }

    private SpatialDistancePolicy.BoundingBox prepare(UUID viewer, MeetupSearchCriteria criteria) {
        var box = spatial.resolveAndValidate(criteria);
        if (box.radiusMode() && criteria.centerType() == MeetupSearchCenterType.DEVICE) {
            usage.save(LocationUsageRecord.create(viewer, LocationUsagePurpose.MEETUP_SEARCH));
        }
        return box;
    }
}
