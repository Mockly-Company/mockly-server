package app.mockly.domain.meetup.repository;

import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse.Marker;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.MeetupSortType;
import app.mockly.domain.meetup.service.MapTile;
import app.mockly.domain.meetup.service.SpatialDistancePolicy.BoundingBox;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.*;

import static app.mockly.domain.meetup.repository.LocalInterviewMeetupRepository.BASE_BOUNDING_BOX_WHERE;
import static app.mockly.domain.meetup.repository.LocalInterviewMeetupRepository.HAVERSINE_H_EXPR;

@Repository
@RequiredArgsConstructor
public class MeetupMapRepository {

    private static final String FROM = " FROM LocalInterviewMeetup m " + BASE_BOUNDING_BOX_WHERE;
    private static final String POINTS = """
            SELECT new app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse$Marker(
                   m.id, m.approximateLatitude, m.approximateLongitude,
                   m.currentParticipants, m.maxParticipants)
            """;

    private final EntityManager entityManager;

    public List<Marker> probe(UUID viewer, Instant now, MeetupSearchCriteria criteria, BoundingBox box, int limit) {
        return query(POINTS + searchFrom(box), Marker.class, parameters(viewer, now, criteria, box))
                .setMaxResults(limit).getResultList();
    }

    public List<Marker> points(UUID viewer, Instant now, MeetupSearchCriteria criteria, BoundingBox box) {
        return query(POINTS + searchFrom(box), Marker.class, parameters(viewer, now, criteria, box))
                .getResultList();
    }

    public record TileBounds(double west, double east, double north, double south) {
        public static TileBounds from(MapTile tile) {
            return new TileBounds(tile.west(), tile.east(), tile.north(), tile.south());
        }
    }

    public Page<LocalInterviewMeetup> selected(
            UUID viewer, Instant now, MeetupSearchCriteria criteria, BoundingBox box,
            List<TileBounds> tiles, List<UUID> ids
    ) {
        var page = PageRequest.of(criteria.page() - 1, criteria.size());
        if (tiles.isEmpty() && ids.isEmpty()) {
            return Page.empty(page);
        }

        var params = parameters(viewer, now, criteria, box);
        String from = searchFrom(box) + selection(tiles, ids, params);
        var content = query("SELECT m" + from + orderBy(box, criteria.sort()), LocalInterviewMeetup.class, params)
                .setFirstResult(Math.toIntExact(page.getOffset()))
                .setMaxResults(page.getPageSize())
                .getResultList();
        return PageableExecutionUtils.getPage(content, page,
                () -> query("SELECT COUNT(m)" + from, Long.class, params).getSingleResult());
    }

    private String searchFrom(BoundingBox box) {
        return box.radiusMode() ? FROM + " AND " + HAVERSINE_H_EXPR + " < :maxHaversineH" : FROM;
    }

    private String orderBy(BoundingBox box, MeetupSortType sort) {
        if (!box.radiusMode()) {
            return " ORDER BY m.startsAt, m.id";
        }
        return sort == MeetupSortType.STARTS_AT
                ? " ORDER BY m.startsAt, " + HAVERSINE_H_EXPR + ", m.id"
                : " ORDER BY " + HAVERSINE_H_EXPR + ", m.startsAt, m.id";
    }

    private String selection(List<TileBounds> tiles, List<UUID> ids, Map<String, Object> params) {
        StringJoiner union = new StringJoiner(" OR ", " AND (", ")");
        if (!ids.isEmpty()) {
            union.add("m.id IN (:ids)");
            params.put("ids", ids);
        }
        for (int i = 0; i < tiles.size(); i++) {
            TileBounds tile = tiles.get(i);
            // XYZ increases east and south. Only the final column and row own their outer edges.
            String east = tile.east() == 180 ? "<=" : "<";
            String south = tile.south() == -90 ? ">=" : ">";
            union.add("(m.approximateLongitude >= :west" + i
                    + " AND m.approximateLongitude " + east + " :east" + i
                    + " AND m.approximateLatitude <= :north" + i
                    + " AND m.approximateLatitude " + south + " :south" + i + ")");
            params.put("west" + i, tile.west());
            params.put("east" + i, tile.east());
            params.put("north" + i, tile.north());
            params.put("south" + i, tile.south());
        }
        return union.toString();
    }

    private Map<String, Object> parameters(UUID viewer, Instant now, MeetupSearchCriteria criteria, BoundingBox box) {
        Map<String, Object> params = new HashMap<>();
        params.put("viewerId", viewer);
        params.put("now", now);
        params.put("minLat", box.minLat());
        params.put("maxLat", box.maxLat());
        params.put("minLng", box.minLng());
        params.put("maxLng", box.maxLng());
        params.put("jobCategory", criteria.jobCategory());
        params.put("jobRole", criteria.jobRole());
        params.put("interviewType", criteria.interviewType());
        params.put("experienceLevel", criteria.experienceLevel());
        if (box.radiusMode()) {
            params.put("originLat", box.originLat());
            params.put("originLng", box.originLng());
            params.put("cosOriginLat", box.cosOriginLat());
            params.put("maxHaversineH", box.maxHaversineH());
        }
        return params;
    }

    private <T> TypedQuery<T> query(String hql, Class<T> type, Map<String, Object> params) {
        TypedQuery<T> query = entityManager.createQuery(hql, type);
        params.forEach(query::setParameter);
        return query;
    }
}
