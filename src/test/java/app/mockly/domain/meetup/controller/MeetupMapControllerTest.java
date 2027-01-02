package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.MeetupApiTestSupport;
import app.mockly.domain.meetup.controller.docs.MeetupMapDocs;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse.Cluster;
import app.mockly.domain.meetup.dto.response.GetMeetupMarkersResponse.Marker;
import app.mockly.domain.meetup.service.MapTile;
import app.mockly.domain.meetup.service.MeetupMapService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static com.epages.restdocs.apispec.MockMvcRestDocumentationWrapper.document;
import static com.epages.restdocs.apispec.ResourceDocumentation.resource;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post;
import static org.springframework.restdocs.operation.preprocess.Preprocessors.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class MeetupMapControllerTest extends MeetupApiTestSupport {

    private static final String RADIUS = """
            {"radius":{"latitude":37.5626,"longitude":126.9247,"radiusMeters":10000,"centerType":"REGION"}}
            """;
    private static final String BOUNDS = """
            {"bounds":{"swLat":37.53,"swLng":126.89,"neLat":37.58,"neLng":126.96}}
            """;
    private static final String FILTERS = """
            {"jobCategory":"DEVELOPER","jobRole":"BACKEND","interviewType":"TECHNICAL","experienceLevel":"JUNIOR"}
            """;

    @MockitoSpyBean
    private MeetupMapService meetupMapService;

    @Test
    void markers_radius() throws Exception {
        UUID id = UUID.randomUUID();
        String tile = MapTile.at(37.5551, 126.9227, 16).id();
        // 집계 기준을 넘는 모임을 모두 저장하지 않고 두 응답 배열을 함께 문서화한다.
        doReturn(new GetMeetupMarkersResponse(501, false,
                List.of(new Marker(id, 37.56, 126.93, 2, 4)),
                List.of(new Cluster(tile, 37.5551, 126.9227, 500))))
                .when(meetupMapService).markers(eq(applicantUser.getId()), any());

        query("markers", """
                {"searchCondition":%s,"filters":%s,"zoomLevel":14,
                 "viewportBounds":{"swLat":37.54,"swLng":126.9,"neLat":37.57,"neLng":126.95}}
                """.formatted(RADIUS, FILTERS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalElements").value(501))
                .andExpect(jsonPath("$.data.viewportDependent").value(false))
                .andExpect(jsonPath("$.data.markers[0].meetupId").value(id.toString()))
                .andExpect(jsonPath("$.data.markers[0].currentParticipants").value(2))
                .andExpect(jsonPath("$.data.markers[0].maxParticipants").value(4))
                .andExpect(jsonPath("$.data.clusters[0].clusterId").value(tile))
                .andExpect(jsonPath("$.data.clusters[0].meetupCount").value(500))
                .andDo(document("meetup-map-markers", maskedRequest(), resource(MeetupMapDocs.markers())));
    }

    @Test
    void markers_bounds_keepSearchOutsideViewport() throws Exception {
        UUID id = saveMeetup("연남동 모의면접").getId();
        query("markers", """
                {"searchCondition":%s,"zoomLevel":14,
                 "viewportBounds":{"swLat":37.3,"swLng":127,"neLat":37.4,"neLng":127.1}}
                """.formatted(BOUNDS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.markers[0].meetupId").value(id.toString()))
                .andExpect(jsonPath("$.data.clusters").isEmpty());
    }

    @Test
    void markers_invalidZoom() throws Exception {
        query("markers", """
                {"searchCondition":%s,"zoomLevel":23,
                 "viewportBounds":{"swLat":37.54,"swLng":126.9,"neLat":37.57,"neLng":126.95}}
                """.formatted(RADIUS))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andDo(document("meetup-map-markers-validation", maskedRequest(), resource(MeetupMapDocs.validationError())));
    }

    @Test
    void clusterSearch_radius() throws Exception {
        UUID id = saveMeetup("연남동 모의면접").getId();
        String tile = MapTile.at(37.5551, 126.9227, 16).id();
        query("cluster-search", """
                {"searchCondition":%s,"filters":%s,"clusterIds":["%s"],"meetupIds":["%s"],
                 "sort":"DISTANCE","page":1,"size":20}
                """.formatted(RADIUS, FILTERS, tile, id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.meetups[0].meetupId").value(id.toString()))
                .andExpect(jsonPath("$.data.meetups[0].distanceMeters").isNumber())
                .andExpect(jsonPath("$.data.pagination.totalElements").value(1))
                .andDo(document("meetup-map-cluster-search", maskedRequest(), resource(MeetupMapDocs.clusterSearch())));
    }

    @Test
    void clusterSearch_bounds_emptyResult() throws Exception {
        query("cluster-search", """
                {"searchCondition":%s,"clusterIds":[],"meetupIds":["%s"]}
                """.formatted(BOUNDS, UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetups").isEmpty())
                .andExpect(jsonPath("$.data.pagination.page").value(1))
                .andExpect(jsonPath("$.data.pagination.size").value(20))
                .andExpect(jsonPath("$.data.pagination.totalElements").value(0));
    }

    @Test
    void clusterSearch_emptySelection() throws Exception {
        query("cluster-search", """
                {"searchCondition":%s,"clusterIds":[],"meetupIds":[]}
                """.formatted(BOUNDS))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andDo(document("meetup-map-cluster-search-validation", maskedRequest(), resource(MeetupMapDocs.validationError())));
    }

    private org.springframework.restdocs.operation.preprocess.OperationRequestPreprocessor maskedRequest() {
        return preprocessRequest(modifyHeaders().set("Authorization", "Bearer {accessToken}"));
    }

    private ResultActions query(String path, String body) throws Exception {
        return mockMvc.perform(post("/api/local-interview-meetups/" + path)
                        .header("Authorization", applicantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(header().string("Cache-Control", "private, no-store"));
    }
}
