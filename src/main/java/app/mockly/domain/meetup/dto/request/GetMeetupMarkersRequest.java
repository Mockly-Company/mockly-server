package app.mockly.domain.meetup.dto.request;

import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.databind.JsonNode;

import static app.mockly.domain.meetup.dto.request.MeetupMapSearchCondition.*;

public record GetMeetupMarkersRequest(
        MeetupMapSearchCondition searchCondition,
        Filters filters,
        Integer zoomLevel,
        MapBounds viewportBounds
) {
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    static GetMeetupMarkersRequest from(JsonNode body) {
        checkFields(body, "searchCondition", "filters", "zoomLevel", "viewportBounds");
        return new GetMeetupMarkersRequest(MeetupMapSearchCondition.from(body.path("searchCondition")),
                Filters.from(body.path("filters")), integer(body, "zoomLevel", null),
                MapBounds.from(body.path("viewportBounds")));
    }

    public MeetupSearchCriteria criteria() {
        if (searchCondition == null) {
            throw invalid();
        }
        return searchCondition.criteria(filters, null, 1, 20);
    }

    public void validate(int budget, int maxZoom) {
        if (zoomLevel == null || zoomLevel < 0 || zoomLevel > maxZoom || viewportBounds == null) {
            throw invalid();
        }
        viewportBounds.validate();
        criteria();
    }
}
