package app.mockly.domain.meetup;

import app.mockly.domain.meetup.repository.LocationUsageRecordRepository;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MeetupMapFlowTest extends MeetupApiTestSupport {
    private static final String ROOT = "/api/local-interview-meetups";
    private static final String CONDITION = """
            "searchCondition":{"radius":{"latitude":37.5626,"longitude":126.9247,"centerType":"DEVICE"}},
            "filters":{"experienceLevel":"JUNIOR"}
            """;

    @Autowired LocationUsageRecordRepository usage;

    @Test
    void ambiguousBodiesFailBeforeDeviceUsage() throws Exception {
        String body = "{" + CONDITION + """
                ,"zoomLevel":12,"viewportBounds":{"swLat":0,"swLng":0,"neLat":1,"neLng":1}}
                """;
        for (String invalid : List.of(body + "{}", "{\"searchCondition\":{}," + body.substring(1))) {
            mockMvc.perform(post(ROOT + "/markers").header("Authorization", applicantToken)
                            .contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }
        assertThat(usage.count()).isZero();
    }

    @Test
    void markersCoverBothPagesAndSelectionUsesIndependentDeviceRecord() throws Exception {
        for (int i = 0; i < 25; i++) saveMeetup("스터디 " + i);
        List<String> ids = new ArrayList<>();
        for (int page : List.of(1, 2)) {
            byte[] response = mockMvc.perform(get(ROOT).header("Authorization", applicantToken)
                            .param("latitude", "37.5626").param("longitude", "126.9247")
                            .param("centerType", "REGION").param("experienceLevel", "JUNIOR")
                            .param("page", Integer.toString(page)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            JsonNode rows = objectMapper.readTree(response).at("/data/meetups");
            assertThat(rows.size()).isEqualTo(page == 1 ? 20 : 5);
            rows.forEach(row -> ids.add(row.get("meetupId").asText()));
        }
        assertThat(usage.count()).isZero();
        JsonNode map = query("/markers", """
                "zoomLevel":12,"viewportBounds":{"swLat":0,"swLng":0,"neLat":1,"neLng":1}
                """);
        List<String> markers = new ArrayList<>();
        map.get("markers").forEach(pin -> markers.add(pin.get("meetupId").asText()));
        assertThat(markers).containsExactlyInAnyOrderElementsOf(ids);
        assertThat(usage.count()).isOne();
        JsonNode selected = query("/cluster-search", """
                "clusterIds":[],"meetupIds":%s,"page":2
                """.formatted(objectMapper.writeValueAsString(markers)));
        assertThat(selected.at("/pagination/totalElements").asInt()).isEqualTo(25);
        assertThat(selected.get("meetups").size()).isEqualTo(5);
        assertThat(selected.at("/meetups/0/meetupId").asText()).isEqualTo(ids.get(20));
        assertThat(usage.count()).isEqualTo(2);
    }

    private JsonNode query(String path, String fields) throws Exception {
        byte[] response = mockMvc.perform(post(ROOT + path).header("Authorization", applicantToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{" + CONDITION + "," + fields + "}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        return objectMapper.readTree(response).get("data");
    }
}
