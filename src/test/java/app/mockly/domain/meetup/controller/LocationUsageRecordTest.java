package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.MeetupApiTestSupport;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocationAcquisitionRoute;
import app.mockly.domain.meetup.entity.LocationUsagePurpose;
import app.mockly.domain.meetup.entity.LocationUsageRecord;
import app.mockly.domain.meetup.repository.LocationUsageRecordRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LocationUsageRecordTest extends MeetupApiTestSupport {

    @Autowired
    private LocationUsageRecordRepository recordRepository;

    @Test
    @DisplayName("내 위치로 검색하면 누가 무엇에 썼는지 남긴다. 중심이 어디인지 알려 주지 않아도 남긴다")
    void search_fromDevice_isRecorded() throws Exception {
        search(applicantToken).andExpect(status().isOk());
        searchFrom("DEVICE").andExpect(status().isOk());

        assertThat(recordRepository.findAll()).hasSize(2).allSatisfy(record -> {
            assertThat(record.getUserId()).isEqualTo(applicantUser.getId());
            assertThat(record.getPurpose()).isEqualTo(LocationUsagePurpose.MEETUP_SEARCH);
            assertThat(record.getAcquisitionRoute()).isEqualTo(LocationAcquisitionRoute.DEVICE);
            assertThat(record.getRecipient()).isNull();
            assertThat(record.getCreatedAt()).isNotNull();
        });
    }

    @Test
    @DisplayName("고른 지역이나 지도 영역으로 검색하면 내 위치를 쓴 것이 아니므로 남기지 않는다")
    void search_fromRegionOrBounds_isNotRecorded() throws Exception {
        saveMeetup("연남동 모의면접");

        searchFrom("REGION")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetups.length()").value(1));
        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", applicantToken)
                        .param("swLat", "37.5").param("swLng", "126.9").param("neLat", "37.6").param("neLng", "127.0"))
                .andExpect(status().isOk());

        assertThat(recordRepository.count()).isZero();
    }

    @Test
    @DisplayName("상세에서 내 위치와의 거리를 계산하면 남기고, 좌표를 보내지 않으면 남기지 않는다")
    void detail_distance_isRecorded() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");

        detail(meetup, applicantToken).andExpect(status().isOk());
        assertThat(recordRepository.count()).isZero();

        detailFromDevice(meetup.getId()).andExpect(jsonPath("$.data.distanceMeters").value(300));

        assertThat(recordRepository.findAll())
                .extracting(LocationUsageRecord::getPurpose)
                .containsExactly(LocationUsagePurpose.MEETUP_DISTANCE);
    }

    @Test
    @DisplayName("거절된 요청은 위치를 쓰지 않았으므로 남기지 않는다")
    void rejectedRequest_isNotRecorded() throws Exception {
        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", applicantToken)
                        .param("latitude", String.valueOf(LATITUDE))
                        .param("longitude", String.valueOf(LONGITUDE))
                        .param("radiusMeters", "50001"))
                .andExpect(status().isBadRequest());
        searchFrom("NO_SUCH_CENTER").andExpect(status().isBadRequest());
        detailFromDevice(UUID.randomUUID()).andExpect(status().isNotFound());

        assertThat(recordRepository.count()).isZero();
    }

    @ParameterizedTest(name = "위도 {0}, 경도 {1}")
    @CsvSource({"91, 127", "37, 181", "NaN, 127", "37, Infinity"})
    @DisplayName("있을 수 없는 좌표로는 검색도 거리 계산도 하지 않고, 위치를 쓴 것으로 남기지도 않는다 (400)")
    void impossibleCoordinates_areRefused(String latitude, String longitude) throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");

        for (String path : new String[]{"", "/" + meetup.getId()}) {
            mockMvc.perform(get("/api/local-interview-meetups" + path)
                            .header("Authorization", applicantToken)
                            .param("latitude", latitude)
                            .param("longitude", longitude))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
        }

        assertThat(recordRepository.count()).isZero();
    }

    private ResultActions searchFrom(String centerType) throws Exception {
        return mockMvc.perform(get("/api/local-interview-meetups")
                .header("Authorization", applicantToken)
                .param("latitude", String.valueOf(LATITUDE))
                .param("longitude", String.valueOf(LONGITUDE))
                .param("centerType", centerType));
    }

    private ResultActions detailFromDevice(UUID meetupId) throws Exception {
        return mockMvc.perform(get("/api/local-interview-meetups/{meetupId}", meetupId)
                .header("Authorization", applicantToken)
                .param("latitude", String.valueOf(LATITUDE))
                .param("longitude", String.valueOf(LONGITUDE)));
    }
}
