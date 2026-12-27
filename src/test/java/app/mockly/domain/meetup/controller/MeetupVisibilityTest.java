package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.MeetupApiTestSupport;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.service.SpatialDistancePolicy;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 관계에 따라 응답에 무엇이 담기는지 확인한다. 규칙 자체는 MeetupAccessPolicyTest가 확인한다. */
class MeetupVisibilityTest extends MeetupApiTestSupport {

    private final SpatialDistancePolicy distancePolicy = new SpatialDistancePolicy();

    @Test
    @DisplayName("상세: 관계가 없거나 신청 중이면 동 이름과 어림한 위치만 보인다")
    void detail_beforeApproval_showsOnlyRoughPlace() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        savePending(meetup, applicantUser);

        assertRoughPlace(detail(meetup, thirdToken), meetup);
        assertRoughPlace(detail(meetup, applicantToken), meetup);
    }

    @Test
    @DisplayName("상세: 거절되거나 취소한 사람에게는 정확한 장소와 이름이 다시 가려진다")
    void detail_afterRejectionOrCancel_hidesExactPlaceAgain() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetupParticipant rejected = savePending(meetup, thirdUser);
        rejected.reject(Instant.now());
        saveApproved(meetup, applicantUser);
        leave(meetup, applicantToken).andExpect(status().isOk());

        assertRoughPlace(detail(meetup, thirdToken), meetup);
        assertRoughPlace(detail(meetup, applicantToken), meetup)
                .andExpect(jsonPath("$.data.participantSummaries[0].nickname").value(nullValue()));
    }

    @Test
    @DisplayName("상세: 확정된 사람과 방장에게는 정확한 장소가 보인다")
    void detail_afterApproval_showsExactPlace() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        saveApproved(meetup, applicantUser);

        for (String token : new String[]{applicantToken, hostToken}) {
            detail(meetup, token)
                    .andExpect(jsonPath("$.data.addressLabel").value("연남동"))
                    .andExpect(jsonPath("$.data.placeName").value("연남동 스터디카페"))
                    .andExpect(jsonPath("$.data.fullAddress").value("서울 마포구 동교로 240 3층 302호"))
                    .andExpect(jsonPath("$.data.latitude").value(LATITUDE))
                    .andExpect(jsonPath("$.data.longitude").value(LONGITUDE));
        }
    }

    @Test
    @DisplayName("상세: 참여자 이름과 participantId는 볼 수 있는 사람에게만, 나 자신의 participantId는 항상 null")
    void detail_participants() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        String approvedId = saveApproved(meetup, applicantUser).getId().toString();
        String hostId = recordOf(meetup, hostUser).getId().toString();

        detail(meetup, thirdToken)
                .andExpect(jsonPath("$.data.participantSummaries[0].nickname").value(nullValue()))
                .andExpect(jsonPath("$.data.participantSummaries[0].participantId").value(hostId))
                .andExpect(jsonPath("$.data.participantSummaries[0].jobRole").value("BACKEND"))
                .andExpect(jsonPath("$.data.participantSummaries[0].experienceYears").value(5))
                .andExpect(jsonPath("$.data.participantSummaries[1].nickname").value(nullValue()))
                .andExpect(jsonPath("$.data.participantSummaries[1].participantId").value(nullValue()));
        detail(meetup, applicantToken)
                .andExpect(jsonPath("$.data.participantSummaries[0].nickname").value("방장메이트"))
                .andExpect(jsonPath("$.data.participantSummaries[0].participantId").value(hostId))
                .andExpect(jsonPath("$.data.participantSummaries[1].nickname").value("신청자나무"))
                .andExpect(jsonPath("$.data.participantSummaries[1].participantId").value(nullValue()));
        detail(meetup, hostToken)
                .andExpect(jsonPath("$.data.participantSummaries[0].participantId").value(nullValue()))
                .andExpect(jsonPath("$.data.participantSummaries[1].nickname").value("신청자나무"))
                .andExpect(jsonPath("$.data.participantSummaries[1].participantId").value(approvedId));
    }

    @Test
    @DisplayName("검색: 방장이 봐도 장소 이름이 없고, 좌표와 거리는 어림한 위치 기준이다")
    void search_usesRoughPlaceForEveryone() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        int roughDistance = distancePolicy.calculateDistanceMeters(
                LATITUDE, LONGITUDE, meetup.getApproximateLatitude(), meetup.getApproximateLongitude());

        search(hostToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetups[0].placeName").doesNotExist())
                .andExpect(jsonPath("$.data.meetups[0].addressLabel").value("연남동"))
                .andExpect(jsonPath("$.data.meetups[0].latitude").value(meetup.getApproximateLatitude()))
                .andExpect(jsonPath("$.data.meetups[0].longitude").value(meetup.getApproximateLongitude()))
                .andExpect(jsonPath("$.data.meetups[0].distanceMeters").value(roughDistance));

        // 실제 위치만 들어가는 좁은 반경으로는 찾을 수 없다
        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", hostToken)
                        .param("latitude", String.valueOf(LATITUDE))
                        .param("longitude", String.valueOf(LONGITUDE))
                        .param("radiusMeters", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetups.length()").value(0));
    }

    @Test
    @DisplayName("상세: 확정된 사람에게도 거리는 어림한 위치로 잰다")
    void detail_distanceUsesRoughPlace() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        saveApproved(meetup, applicantUser);

        mockMvc.perform(get("/api/local-interview-meetups/{meetupId}", meetup.getId())
                        .header("Authorization", applicantToken)
                        .param("latitude", String.valueOf(LATITUDE))
                        .param("longitude", String.valueOf(LONGITUDE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.distanceMeters").value(distancePolicy.calculateDistanceMeters(
                        LATITUDE, LONGITUDE, meetup.getApproximateLatitude(), meetup.getApproximateLongitude())));
    }

    @Test
    @DisplayName("내 모임: 확정된 모임은 정확한 장소, 신청 중인 모임은 어림한 위치")
    void myMeetups_placeFollowsRelation() throws Exception {
        LocalInterviewMeetup approved = saveMeetup("확정된 모임");
        saveApproved(approved, applicantUser);
        LocalInterviewMeetup pending = saveMeetup(thirdUser, "신청 중인 모임", LATITUDE, LONGITUDE,
                approved.getStartsAt().plusSeconds(60), 4);
        savePending(pending, applicantUser);

        myMeetups(applicantToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetups[0].placeName").value("연남동 스터디카페"))
                .andExpect(jsonPath("$.data.meetups[0].latitude").value(LATITUDE))
                .andExpect(jsonPath("$.data.meetups[1].placeName").value(nullValue()))
                .andExpect(jsonPath("$.data.meetups[1].addressLabel").value("연남동"))
                .andExpect(jsonPath("$.data.meetups[1].latitude").value(pending.getApproximateLatitude()));
    }

    @Test
    @DisplayName("신청자 목록: userId를 보내지 않고, 방장 자신의 participantId는 null이다")
    void applicants_exposeParticipantIdOnly() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        String applicantId = savePending(meetup, applicantUser).getId().toString();

        mockMvc.perform(get("/api/local-interview-meetups/{meetupId}/participants", meetup.getId())
                        .header("Authorization", hostToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.participants[0].isHost").value(true))
                .andExpect(jsonPath("$.data.participants[0].participantId").value(nullValue()))
                .andExpect(jsonPath("$.data.participants[1].participantId").value(applicantId))
                .andExpect(jsonPath("$.data.participants[1].nickname").value("신청자나무"))
                .andExpect(jsonPath("$.data.participants[1].userId").doesNotExist());
    }

    @Test
    @DisplayName("심사: 다른 모임의 participantId로는 승인할 수 없다 (404)")
    void review_participantOfAnotherMeetup_returnsNotFound() throws Exception {
        LocalInterviewMeetup mine = saveMeetup("내 모임");
        LocalInterviewMeetup others = saveMeetup(thirdUser, "남의 모임", LATITUDE, LONGITUDE, mine.getStartsAt(), 4);
        UUID foreignId = savePending(others, applicantUser).getId();

        review(mine, foreignId, "APPROVED")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    @DisplayName("만들기: 어림한 위치는 200~400m 떨어지고, 같은 방장이 같은 곳에서 다시 열면 바뀌지 않는다")
    void create_roughPlaceIsFixedPerPlace() throws Exception {
        LocalInterviewMeetup first = createAt(37.4980, 127.0276);
        // 지도에서 다시 고르면 좌표가 몇 미터씩 달라진다
        LocalInterviewMeetup samePlace = createAt(37.4981, 127.0277);
        LocalInterviewMeetup elsewhere = createAt(37.5551, 126.9707);

        for (LocalInterviewMeetup meetup : new LocalInterviewMeetup[]{first, samePlace, elsewhere}) {
            assertThat(roughOffset(meetup)).isBetween(200, 400);
        }
        assertThat(samePlace.getApproximateLatitude()).isEqualTo(first.getApproximateLatitude());
        assertThat(samePlace.getApproximateLongitude()).isEqualTo(first.getApproximateLongitude());
        assertThat(elsewhere.getApproximateLatitude()).isNotEqualTo(first.getApproximateLatitude());
    }

    private LocalInterviewMeetup createAt(double latitude, double longitude) throws Exception {
        String body = create(createRequest().put("latitude", latitude).put("longitude", longitude), hostToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode data = objectMapper.readTree(body).path("data");
        return meetupRepository.findById(UUID.fromString(data.path("meetupId").asText())).orElseThrow();
    }

    private int roughOffset(LocalInterviewMeetup meetup) {
        return distancePolicy.calculateDistanceMeters(meetup.getLatitude(), meetup.getLongitude(),
                meetup.getApproximateLatitude(), meetup.getApproximateLongitude());
    }

    private ResultActions assertRoughPlace(ResultActions detail, LocalInterviewMeetup meetup) throws Exception {
        return detail
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value(meetup.getTitle()))
                .andExpect(jsonPath("$.data.addressLabel").value("연남동"))
                .andExpect(jsonPath("$.data.placeName").value(nullValue()))
                .andExpect(jsonPath("$.data.fullAddress").value(nullValue()))
                .andExpect(jsonPath("$.data.latitude").value(meetup.getApproximateLatitude()))
                .andExpect(jsonPath("$.data.longitude").value(meetup.getApproximateLongitude()));
    }
}
