package app.mockly.domain.meetup.dto.request;

import app.mockly.domain.meetup.entity.*;
import app.mockly.global.exception.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

class MeetupMapRequestTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private static final String MARKERS = """
            {"searchCondition":{"radius":{"latitude":37.1,"longitude":127,"centerType":"DEVICE"}},
             "filters":{"jobCategory":"DEVELOPER","jobRole":"BACKEND","interviewType":"TECHNICAL","experienceLevel":"MID"},
             "zoomLevel":22,"viewportBounds":{"swLat":-90,"swLng":-180,"neLat":90,"neLng":180}}
            """;
    private static final String SEARCH = """
            {"searchCondition":{"bounds":{"swLat":1,"swLng":2,"neLat":1,"neLng":3}},
             "clusterIds":["v1:1:0:0","v1:24:16777215:0","v1:1:0:0"],
             "meetupIds":["550e8400-e29b-41d4-a716-446655440000"]}
            """;

    @Test
    void keepsViewportSeparateAndDefaultsRadius() throws Exception {
        var request = mapper.readValue(MARKERS, GetMeetupMarkersRequest.class);
        request.validate(1000, 22);
        var criteria = request.criteria();
        assertThat(criteria.latitude()).isEqualTo(37.1);
        assertThat(criteria.swLat()).isNull();
        assertThat(criteria.radiusMeters()).isEqualTo(3000);
        assertThat(criteria.centerType()).isEqualTo(MeetupSearchCenterType.DEVICE);
        assertThat(criteria.sort()).isEqualTo(MeetupSortType.DISTANCE);
        assertThat(criteria.jobCategory()).isEqualTo(MeetupJobCategory.DEVELOPER);
        assertThat(criteria.jobRole()).isEqualTo(MeetupJobRole.BACKEND);
        assertThat(criteria.interviewType()).isEqualTo(MeetupInterviewType.TECHNICAL);
        assertThat(criteria.experienceLevel()).isEqualTo(MeetupExperienceLevel.MID);
        assertThat(request.viewportBounds().swLat()).isEqualTo(-90);
    }

    @Test
    void acceptsDisjointLevelsAndCountsDuplicatesBeforeBudgetCheck() throws Exception {
        var request = mapper.readValue(SEARCH, SearchMeetupClustersRequest.class);
        request.validate(4, 22);
        assertThat(request.meetupIds()).containsExactly(UUID.fromString("550e8400-e29b-41d4-a716-446655440000"));
        assertThat(request.criteria().sort()).isEqualTo(MeetupSortType.STARTS_AT);
        assertThat(request.criteria().page()).isOne();
        assertThat(request.criteria().size()).isEqualTo(20);
        assertThat(request.criteria().radiusMeters()).isNull();
        assertThatThrownBy(() -> request.validate(3, 22)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> request.validate(4, 21)).isInstanceOf(BusinessException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "23", "1.5", "null", "\"2\""})
    void rejectsInvalidZoom(String value) {
        invalidMarkers(MARKERS.replace(":22", ":" + value));
    }

    @Test
    void rejectsInvalidConditionsAndCoordinates() {
        invalidMarkers(MARKERS.replace("\"radius\":", "\"bounds\":{},\"radius\":"));
        invalidMarkers(MARKERS.replace("\"radius\":", "\"radiusMeters\":"));
        invalidMarkers(MARKERS.replace("37.1", "91"));
        invalidMarkers(MARKERS.replace("37.1", "\"37.1\""));
        invalidMarkers(MARKERS.replace("127", "null"));
        invalidMarkers(MARKERS.replace(",\"centerType\":\"DEVICE\"", ""));
        invalidMarkers(MARKERS.replace("127", "127,\"radiusMeters\":1.5"));
        invalidMarkers(MARKERS.replace("127", "127,\"radiusMeters\":50001"));
        invalidMarkers(MARKERS.replace("\"MID\"", "0"));
        invalidMarkers(MARKERS.replace("experienceLevel", "experienceLevels"));
        invalidMarkers(MARKERS.replace(":22", ":22,\"page\":1"));
        invalidMarkers(MARKERS.replace("-180", "null"));
        invalidMarkers(MARKERS.replace("-90", "10").replace(":90", ":9"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"v1:4:0:0", "v1:25:0:0", "v1:2:4:0", "bad"})
    void rejectsAncestorsAndInvalidTiles(String tile) {
        invalidSearch(SEARCH.replace("v1:24:16777215:0", tile));
    }

    @Test
    void rejectsInvalidSelectionAndPagination() {
        String id = "\"550e8400-e29b-41d4-a716-446655440000\"";
        invalidSearch(SEARCH.replace(id, "null"));
        invalidSearch(SEARCH.replace(id, "\"1-1-1-1-1\""));
        invalidSearch(SEARCH.replace("\"v1:24:16777215:0\"", "null"));
        invalidSearch(SEARCH.replace("meetupIds", "missing"));
        invalidSearch(SEARCH.replace("\"clusterIds\"", "\"zoomLevel\":10,\"clusterIds\""));
        invalidSearch(SEARCH.substring(0, SEARCH.indexOf("\"clusterIds\"")) + "\"clusterIds\":[],\"meetupIds\":[]}");
        for (String field : new String[]{"\"page\":0", "\"size\":51", "\"size\":2.5", "\"page\":null", "\"sort\":\"DISTANCE\""}) {
            invalidSearch(SEARCH.replace("\"clusterIds\"", field + ",\"clusterIds\""));
        }
    }

    private void invalidMarkers(String json) {
        assertThatThrownBy(() -> mapper.readValue(json, GetMeetupMarkersRequest.class).validate(1000, 22))
                .isInstanceOfAny(JsonProcessingException.class, BusinessException.class);
    }

    private void invalidSearch(String json) {
        assertThatThrownBy(() -> mapper.readValue(json, SearchMeetupClustersRequest.class).validate(1000, 22))
                .isInstanceOfAny(JsonProcessingException.class, BusinessException.class);
    }
}
