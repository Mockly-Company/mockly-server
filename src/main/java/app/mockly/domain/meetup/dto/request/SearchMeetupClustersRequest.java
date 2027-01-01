package app.mockly.domain.meetup.dto.request;

import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import app.mockly.domain.meetup.entity.MeetupSortType;
import app.mockly.domain.meetup.service.MapTile;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static app.mockly.domain.meetup.dto.request.MeetupMapSearchCondition.*;

public record SearchMeetupClustersRequest(
        MeetupMapSearchCondition searchCondition,
        Filters filters,
        List<String> clusterIds,
        List<UUID> meetupIds,
        MeetupSortType sort,
        Integer page,
        Integer size
) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    static SearchMeetupClustersRequest from(JsonNode body) {
        checkFields(body, "searchCondition", "filters", "clusterIds", "meetupIds", "sort", "page", "size");
        return new SearchMeetupClustersRequest(MeetupMapSearchCondition.from(body.path("searchCondition")),
                Filters.from(body.path("filters")), ids(body.path("clusterIds")),
                ids(body.path("meetupIds")).stream().map(SearchMeetupClustersRequest::uuid).toList(),
                option(body, "sort", MeetupSortType.class, null),
                integer(body, "page", 1), integer(body, "size", 20));
    }

    private static List<String> ids(JsonNode node) {
        if (!node.isArray()) {
            throw invalid();
        }
        List<String> ids = new ArrayList<>(node.size());
        for (JsonNode id : node) {
            if (!id.isTextual()) {
                throw invalid();
            }
            ids.add(id.textValue());
        }
        return List.copyOf(ids);
    }

    private static UUID uuid(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equalsIgnoreCase(value)) {
                throw invalid();
            }
            return id;
        } catch (IllegalArgumentException e) {
            throw invalid();
        }
    }

    public MeetupSearchCriteria criteria() {
        if (searchCondition == null) {
            throw invalid();
        }
        return searchCondition.criteria(filters, sort, page == null ? 1 : page, size == null ? 20 : size);
    }

    public void validate(int budget, int maxZoom) {
        if (clusterIds == null || meetupIds == null || (clusterIds.isEmpty() && meetupIds.isEmpty())
                || (long) clusterIds.size() + meetupIds.size() > budget
                || meetupIds.stream().anyMatch(java.util.Objects::isNull)) {
            throw invalid();
        }
        criteria();
        var tiles = new HashSet<MapTile>();
        for (String id : clusterIds) {
            if (id == null) {
                throw invalid();
            }
            MapTile tile = MapTile.parse(id);
            if (tile.level() > maxZoom + 2) {
                throw invalid();
            }
            if (tiles.contains(tile)) {
                continue;
            }
            for (MapTile previous : tiles) {
                if (previous.contains(tile) || tile.contains(previous)) {
                    throw invalid();
                }
            }
            tiles.add(tile);
        }
    }
}
