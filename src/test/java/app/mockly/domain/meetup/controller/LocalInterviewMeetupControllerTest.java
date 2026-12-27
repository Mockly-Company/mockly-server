package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.MeetupApiTestSupport;
import app.mockly.domain.meetup.controller.docs.LocalInterviewMeetupDocs;
import app.mockly.domain.meetup.dto.request.CreateMeetupParticipantRequest;
import app.mockly.domain.meetup.dto.request.UpdateMeetupParticipantStatusRequest;
import app.mockly.domain.meetup.entity.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static com.epages.restdocs.apispec.MockMvcRestDocumentationWrapper.document;
import static com.epages.restdocs.apispec.ResourceDocumentation.resource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LocalInterviewMeetupControllerTest extends MeetupApiTestSupport {

    @Test
    @DisplayName("GET /api/local-interview-meetups - 성공: 반경 검색 시 거리순 정렬 및 distanceMeters 반환")
    void searchMeetups_radius_success() throws Exception {
        Instant now = Instant.now();
        saveMeetup(hostUser, "연남동 백엔드 기술면접 스터디", 37.5626, 126.9247,
                now.plus(2, ChronoUnit.DAYS), 4);
        saveMeetup(hostUser, "신촌역 백엔드 설계 면접", 37.5552, 126.9369,
                now.plus(3, ChronoUnit.DAYS), 4);
        // 이미 시작 시각이 지난 모임은 탐색에서 제외됨
        saveMeetup(hostUser, "지난 연남동 모임", 37.5626, 126.9247,
                now.minus(1, ChronoUnit.HOURS), 4);

        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", applicantToken)
                        .param("latitude", "37.5626")
                        .param("longitude", "126.9247")
                        .param("radiusMeters", "3000")
                        .param("centerType", "DEVICE")
                        .param("jobCategory", "DEVELOPER")
                        .param("jobRole", "BACKEND")
                        .param("interviewType", "TECHNICAL")
                        .param("experienceLevel", "JUNIOR")
                        .param("sort", "DISTANCE")
                        .param("page", "1")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.meetups.length()").value(2))
                .andExpect(jsonPath("$.data.meetups[0].title").value("연남동 백엔드 기술면접 스터디"))
                .andExpect(jsonPath("$.data.meetups[0].distanceMeters").value(300))
                .andExpect(jsonPath("$.data.meetups[1].distanceMeters").isNumber())
                .andExpect(jsonPath("$.data.pagination.page").value(1))
                .andExpect(jsonPath("$.data.pagination.totalElements").value(2))
                .andExpect(jsonPath("$.data.pagination.hasNext").value(false))
                .andDo(document("meetup-search",
                        resource(LocalInterviewMeetupDocs.searchSuccess())
                ));
    }

    @Test
    @DisplayName("모임 찾기와 내 모임 - 성공: 모임마다 모집 마감 시각을 보낸다")
    void lists_returnRecruitDeadline() throws Exception {
        Instant startsAt = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        LocalInterviewMeetup meetup = saveMeetup(hostUser, "연남동 모의면접", LATITUDE, LONGITUDE, startsAt, 4);
        String recruitDeadline = meetup.getRecruitDeadline().toString();

        search(applicantToken)
                .andExpect(jsonPath("$.data.meetups[0].recruitDeadline").value(recruitDeadline));
        myMeetups(hostToken)
                .andExpect(jsonPath("$.data.meetups[0].recruitDeadline").value(recruitDeadline));
    }

    @Test
    @DisplayName("GET /api/local-interview-meetups - 성공: DB 레벨 Haversine 반경 필터링(바운딩박스 모서리 제외) 및 페이지네이션 정확성, size 상한 검증")
    void searchMeetups_dbPaginationAndRadiusExclusion() throws Exception {
        Instant now = Instant.now();
        // 1. 중심점 (어림한 위치 기준 300m)
        saveMeetup(hostUser, "연남동 300m 모임", 37.5626, 126.9247,
                now.plus(2, ChronoUnit.DAYS), 4);
        // 2. 반경 내
        saveMeetup(hostUser, "신촌역 1.2km 모임", 37.5552, 126.9369,
                now.plus(3, ChronoUnit.DAYS), 4);
        // 3. 바운딩박스 내부 모서리지만 원형 반경(3000m) 바깥인 지점 (DB Haversine 조건에서 제외되어야 함)
        saveMeetup(hostUser, "바운딩박스 모서리 반경 밖 모임", 37.5868, 126.9525,
                now.plus(4, ChronoUnit.DAYS), 4);

        // page 1 (size=1) -> totalElements=2, totalPages=2, hasNext=true
        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", applicantToken)
                        .param("latitude", "37.5626")
                        .param("longitude", "126.9247")
                        .param("radiusMeters", "3000")
                        .param("sort", "DISTANCE")
                        .param("page", "1")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetups.length()").value(1))
                .andExpect(jsonPath("$.data.meetups[0].title").value("연남동 300m 모임"))
                .andExpect(jsonPath("$.data.pagination.page").value(1))
                .andExpect(jsonPath("$.data.pagination.size").value(1))
                .andExpect(jsonPath("$.data.pagination.totalElements").value(2))
                .andExpect(jsonPath("$.data.pagination.totalPages").value(2))
                .andExpect(jsonPath("$.data.pagination.hasNext").value(true));

        // page 2 (size=1) -> 두 번째 모임 반환, hasNext=false
        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", applicantToken)
                        .param("latitude", "37.5626")
                        .param("longitude", "126.9247")
                        .param("radiusMeters", "3000")
                        .param("sort", "DISTANCE")
                        .param("page", "2")
                        .param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meetups.length()").value(1))
                .andExpect(jsonPath("$.data.meetups[0].title").value("신촌역 1.2km 모임"))
                .andExpect(jsonPath("$.data.pagination.page").value(2))
                .andExpect(jsonPath("$.data.pagination.totalElements").value(2))
                .andExpect(jsonPath("$.data.pagination.totalPages").value(2))
                .andExpect(jsonPath("$.data.pagination.hasNext").value(false));

        // size > 50 요청 시 400 VALIDATION_ERROR
        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", applicantToken)
                        .param("latitude", "37.5626")
                        .param("longitude", "126.9247")
                        .param("radiusMeters", "3000")
                        .param("page", "1")
                        .param("size", "51"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @ParameterizedTest(name = "page={0}, size={1}")
    @CsvSource({"0, 20", "1, 0", "1, 51", "2147483647, 50"})
    @DisplayName("GET /api/local-interview-meetups - 실패: 범위를 벗어난 페이지는 500이 아니라 400")
    void searchMeetups_invalidPage(String page, String size) throws Exception {
        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", applicantToken)
                        .param("latitude", "37.5626")
                        .param("longitude", "126.9247")
                        .param("page", page)
                        .param("size", size))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("GET /api/local-interview-meetups - 성공: 지도 영역(bounds) 검색 시 distanceMeters는 null")
    void searchMeetups_bounds_success() throws Exception {
        Instant now = Instant.now();
        saveMeetup(hostUser, "합정역 모의면접", 37.5496, 126.9139,
                now.plus(2, ChronoUnit.DAYS), 4);

        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", applicantToken)
                        .param("swLat", "37.5400")
                        .param("swLng", "126.9000")
                        .param("neLat", "37.5700")
                        .param("neLng", "126.9500")
                        .param("sort", "STARTS_AT")
                        .param("page", "1")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.meetups.length()").value(1))
                .andExpect(jsonPath("$.data.meetups[0].distanceMeters").value(nullValue()))
                .andDo(document("meetup-search-bounds",
                        resource(LocalInterviewMeetupDocs.searchBoundsSuccess())
                ));
    }

    @Test
    @DisplayName("GET /api/local-interview-meetups - 실패: 반경과 영역 파라미터 동시 전달 시 400 VALIDATION_ERROR")
    void searchMeetups_xorViolation_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", applicantToken)
                        .param("latitude", "37.5626")
                        .param("longitude", "126.9247")
                        .param("swLat", "37.5400")
                        .param("swLng", "126.9000")
                        .param("neLat", "37.5700")
                        .param("neLng", "126.9500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andDo(document("meetup-search-validation-error",
                        resource(LocalInterviewMeetupDocs.searchValidationError())
                ));
    }

    @Test
    @DisplayName("GET /api/local-interview-meetups - 실패: 영역 검색에는 거리를 잴 기준이 없어 DISTANCE 정렬을 400으로 거절한다")
    void searchMeetups_boundsWithDistanceSort_returnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", applicantToken)
                        .param("swLat", "37.5400")
                        .param("swLng", "126.9000")
                        .param("neLat", "37.5700")
                        .param("neLng", "126.9500")
                        .param("sort", "DISTANCE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("GET /api/local-interview-meetups/:meetupId - 성공: 미승인 사용자는 fullAddress가 null, 방장/승인 참여자는 상세 주소 공개")
    void getMeetupDetail_addressPrivacyAndHostVisibility() throws Exception {
        Instant now = Instant.now();
        LocalInterviewMeetup meetup = saveMeetup(hostUser, "연남동 스터디룸 기술면접", 37.5626, 126.9247,
                now.plus(3, ChronoUnit.DAYS), 4);

        // 1. 미참여 제3자 조회 -> fullAddress == null, myParticipationStatus == null, amIHost == false
        mockMvc.perform(get("/api/local-interview-meetups/{meetupId}", meetup.getId())
                        .header("Authorization", thirdToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullAddress").value(nullValue()))
                .andExpect(jsonPath("$.data.myParticipationStatus").value(nullValue()))
                .andExpect(jsonPath("$.data.amIHost").value(false));

        // 2. 신청 후 PENDING 상태 -> 여전히 fullAddress == null
        LocalInterviewMeetupParticipant pendingApplicant = savePending(meetup, applicantUser);
        mockMvc.perform(get("/api/local-interview-meetups/{meetupId}", meetup.getId())
                        .header("Authorization", applicantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullAddress").value(nullValue()))
                .andExpect(jsonPath("$.data.myParticipationStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.amIHost").value(false));

        // 3. APPROVED 승인 후 -> fullAddress 공개!
        pendingApplicant.approve(now);
        participantRepository.saveAndFlush(pendingApplicant);
        meetupRepository.saveAndFlush(meetup);

        mockMvc.perform(get("/api/local-interview-meetups/{meetupId}", meetup.getId())
                        .header("Authorization", applicantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.meetupId").value(meetup.getId().toString()))
                .andExpect(jsonPath("$.data.fullAddress").value("서울 마포구 동교로 240 3층 302호"))
                .andExpect(jsonPath("$.data.myParticipationStatus").value("APPROVED"))
                .andExpect(jsonPath("$.data.amIHost").value(false))
                .andExpect(jsonPath("$.data.isFull").value(false))
                .andExpect(jsonPath("$.data.participantSummaries.length()").value(2))
                .andDo(document("meetup-detail",
                        resource(LocalInterviewMeetupDocs.detailSuccess())
                ));
    }

    @Test
    @DisplayName("GET /api/local-interview-meetups/:meetupId - 실패: 존재하지 않는 모임 (404)")
    void getMeetupDetail_notFound() throws Exception {
        mockMvc.perform(get("/api/local-interview-meetups/{meetupId}", UUID.randomUUID())
                        .header("Authorization", applicantToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"))
                .andDo(document("meetup-detail-not-found",
                        resource(LocalInterviewMeetupDocs.detailNotFound())
                ));
    }

    @Test
    @DisplayName("POST /api/local-interview-meetups - 성공: 생성자가 HOST + APPROVED로 자동 등록되고 currentParticipants=1 (201)")
    void createMeetup_success() throws Exception {
        String responseBody = create(createRequest(), hostToken)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.meetupId").isNotEmpty())
                .andDo(document("meetup-create",
                        resource(LocalInterviewMeetupDocs.createSuccess())
                ))
                .andReturn()
                .getResponse()
                .getContentAsString();

        String createdId = objectMapper.readTree(responseBody).path("data").path("meetupId").asText();
        LocalInterviewMeetup saved = meetupRepository.findById(UUID.fromString(createdId)).orElseThrow();
        assertThat(saved.getCurrentParticipants()).isEqualTo(1);

        LocalInterviewMeetupParticipant hostParticipant = participantRepository
                .findByMeetupIdAndUserId(saved.getId(), hostUser.getId())
                .orElseThrow();
        assertThat(hostParticipant.isHost()).isTrue();
        assertThat(hostParticipant.getStatus()).isEqualTo(MeetupParticipationStatus.APPROVED);
        assertThat(hostParticipant.getExperienceYears()).isEqualTo(5);
        assertThat(hostParticipant.getExperienceLevel()).isEqualTo(MeetupExperienceLevel.MID);
    }

    @Test
    @DisplayName("참여자 스냅샷: 모집 대상이 아니라 각자의 저장된 프로필을 기록하고, 프로필을 바꿔도 지난 기록은 그대로다")
    void participantProfileSnapshot_comesFromSavedProfile() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("주니어 백엔드 모집");
        join(meetup, applicantToken).andExpect(status().isOk());

        applicantUser.updateProfile("신청자나무", "DESIGNER", null, 9);
        userRepository.saveAndFlush(applicantUser);

        LocalInterviewMeetupParticipant applicant = participantRepository
                .findByMeetupIdAndUserId(meetup.getId(), applicantUser.getId())
                .orElseThrow();
        assertThat(meetup.getJobRole()).isEqualTo(MeetupJobRole.BACKEND);
        assertThat(applicant.getJobCategory()).isEqualTo(MeetupJobCategory.DEVELOPER);
        assertThat(applicant.getJobRole()).isEqualTo(MeetupJobRole.FRONTEND);
        assertThat(applicant.getExperienceYears()).isEqualTo(2);
        assertThat(applicant.getExperienceLevel()).isEqualTo(MeetupExperienceLevel.JUNIOR);
    }

    @Test
    @DisplayName("프로필이 비어 있으면 모임을 만들 수도 신청할 수도 없다 (400 PROFILE_REQUIRED)")
    void profileRequired() throws Exception {
        String newcomerToken = tokenOf(saveUser("newcomer", "구글계정이름", null, null, null));
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");

        create(createRequest(), newcomerToken)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("PROFILE_REQUIRED"))
                .andDo(document("meetup-create-profile-required",
                        resource(LocalInterviewMeetupDocs.createProfileRequired())
                ));
        join(meetup, newcomerToken)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("PROFILE_REQUIRED"))
                .andDo(document("meetup-join-profile-required",
                        resource(LocalInterviewMeetupDocs.joinProfileRequired())
                ));
    }

    @Test
    @DisplayName("POST /api/local-interview-meetups - 디자이너 모임은 무엇을 보내도 직무 없이 저장한다")
    void createMeetup_nonDeveloper_hasNoJobRole() throws Exception {
        String body = create(createRequest().put("jobCategory", "DESIGNER").put("jobRole", "FRONTEND"), hostToken)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        UUID meetupId = UUID.fromString(objectMapper.readTree(body).path("data").path("meetupId").asText());
        assertThat(meetupRepository.findById(meetupId).orElseThrow().getJobRole()).isNull();
    }

    @Test
    @DisplayName("POST /api/local-interview-meetups - 실패: 개발자 모임에 직무가 없으면 400 VALIDATION_ERROR")
    void createMeetup_developerWithoutJobRole_returnsBadRequest() throws Exception {
        create(createRequest().putNull("jobRole"), hostToken)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("POST /api/local-interview-meetups - 실패: 시작이나 모집 마감이 이미 지났으면 400 VALIDATION_ERROR")
    void createMeetup_inThePast_returnsBadRequest() throws Exception {
        Instant now = Instant.now();

        create(createRequest()
                .put("startsAt", now.minus(1, ChronoUnit.HOURS).toString())
                .put("endsAt", now.plus(1, ChronoUnit.HOURS).toString())
                .put("recruitDeadline", now.minus(2, ChronoUnit.HOURS).toString()), hostToken)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
        create(createRequest()
                .put("recruitDeadline", now.minus(1, ChronoUnit.MINUTES).toString()), hostToken)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("POST /api/local-interview-meetups - 실패: recruitDeadline이 startsAt 이후면 400 VALIDATION_ERROR")
    void createMeetup_invalidDeadline_returnsBadRequest() throws Exception {
        create(createRequest().put("recruitDeadline", Instant.now().plus(5, ChronoUnit.DAYS).toString()), hostToken)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andDo(document("meetup-create-validation-error",
                        resource(LocalInterviewMeetupDocs.createValidationError())
                ));
    }

    @Test
    @DisplayName("GET /api/local-interview-meetups/me - 성공: 방장 모임의 pendingApplicantCount와 참여 모임을 함께 반환")
    void getMyMeetups_success() throws Exception {
        Instant now = Instant.now();
        LocalInterviewMeetup hostedMeetup = saveMeetup(hostUser, "내가 만든 연남동 모임", 37.5626, 126.9247,
                now.plus(2, ChronoUnit.DAYS), 4);
        savePending(hostedMeetup, applicantUser);

        mockMvc.perform(get("/api/local-interview-meetups/me")
                        .header("Authorization", hostToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.meetups.length()").value(1))
                .andExpect(jsonPath("$.data.meetups[0].role").value("HOST"))
                .andExpect(jsonPath("$.data.meetups[0].myParticipationStatus").value("APPROVED"))
                .andExpect(jsonPath("$.data.meetups[0].pendingApplicantCount").value(1))
                .andExpect(jsonPath("$.data.meetups[0].endsAt").isNotEmpty())
                .andDo(document("meetup-mine",
                        resource(LocalInterviewMeetupDocs.myMeetupsSuccess())
                ));
    }

    @Test
    @DisplayName("POST /api/local-interview-meetups/:meetupId/participants - 성공 및 중복/본인/마감 검증, 취소 후 재신청 허용")
    void joinMeetup_flows() throws Exception {
        Instant now = Instant.now();
        LocalInterviewMeetup meetup = saveMeetup(hostUser, "합정동 프론트엔드 스터디", 37.5496, 126.9139,
                now.plus(2, ChronoUnit.DAYS), 4);

        // 1. 정상 신청 (200)
        CreateMeetupParticipantRequest joinRequest = new CreateMeetupParticipantRequest("함께 연습해요!");
        mockMvc.perform(post("/api/local-interview-meetups/{meetupId}/participants", meetup.getId())
                        .header("Authorization", applicantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(joinRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andDo(document("meetup-join",
                        resource(LocalInterviewMeetupDocs.joinSuccess())
                ));

        // 2. 중복 신청 시 400 DUPLICATE_RESOURCE
        mockMvc.perform(post("/api/local-interview-meetups/{meetupId}/participants", meetup.getId())
                        .header("Authorization", applicantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateMeetupParticipantRequest("중복 신청"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("DUPLICATE_RESOURCE"))
                .andDo(document("meetup-join-duplicate",
                        resource(LocalInterviewMeetupDocs.joinDuplicate())
                ));

        // 3. 방장 본인 모임 신청 시 400 VALIDATION_ERROR
        mockMvc.perform(post("/api/local-interview-meetups/{meetupId}/participants", meetup.getId())
                        .header("Authorization", hostToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateMeetupParticipantRequest("방장 신청"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andDo(document("meetup-join-validation-error",
                        resource(LocalInterviewMeetupDocs.joinValidationError())
                ));

        // 4. 신청 취소 후 재신청 가능 검증
        mockMvc.perform(delete("/api/local-interview-meetups/{meetupId}/participants/me", meetup.getId())
                        .header("Authorization", applicantToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/local-interview-meetups/{meetupId}/participants", meetup.getId())
                        .header("Authorization", applicantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreateMeetupParticipantRequest("다시 신청합니다!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    @DisplayName("DELETE /api/local-interview-meetups/:meetupId/participants/me - 승인 참여자 취소 시 currentParticipants 감소 및 방장 탈퇴 차단")
    void leaveMeetup_decrementsApprovedCountAndBlocksHost() throws Exception {
        Instant now = Instant.now();
        LocalInterviewMeetup meetup = saveMeetup(hostUser, "신촌 면접 스터디", 37.5552, 126.9369,
                now.plus(2, ChronoUnit.DAYS), 4);
        saveApproved(meetup, applicantUser);
        assertThat(meetup.getCurrentParticipants()).isEqualTo(2);

        // 승인된 참여자 취소 -> currentParticipants 1로 감소
        mockMvc.perform(delete("/api/local-interview-meetups/{meetupId}/participants/me", meetup.getId())
                        .header("Authorization", applicantToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andDo(document("meetup-leave",
                        resource(LocalInterviewMeetupDocs.leaveSuccess())
                ));

        assertThat(meetupRepository.findById(meetup.getId()).orElseThrow().getCurrentParticipants()).isEqualTo(1);

        // 방장 탈퇴 시도 -> 400 VALIDATION_ERROR
        mockMvc.perform(delete("/api/local-interview-meetups/{meetupId}/participants/me", meetup.getId())
                        .header("Authorization", hostToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andDo(document("meetup-leave-host-forbidden",
                        resource(LocalInterviewMeetupDocs.leaveValidationError())
                ));
    }

    @Test
    @DisplayName("GET /api/local-interview-meetups/:meetupId/participants - 방장만 조회 가능하며 비방장은 403 FORBIDDEN")
    void getMeetupApplicants_hostOnly() throws Exception {
        Instant now = Instant.now();
        LocalInterviewMeetup meetup = saveMeetup(hostUser, "종각역 스터디", 37.5702, 126.9831,
                now.plus(2, ChronoUnit.DAYS), 4);
        savePending(meetup, applicantUser);

        mockMvc.perform(get("/api/local-interview-meetups/{meetupId}/participants", meetup.getId())
                        .header("Authorization", hostToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.participants.length()").value(2))
                .andExpect(jsonPath("$.data.participants[0].isHost").value(true))
                .andExpect(jsonPath("$.data.participants[1].status").value("PENDING"))
                .andDo(document("meetup-applicants",
                        resource(LocalInterviewMeetupDocs.applicantsSuccess())
                ));

        mockMvc.perform(get("/api/local-interview-meetups/{meetupId}/participants", meetup.getId())
                        .header("Authorization", applicantToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"))
                .andDo(document("meetup-applicants-forbidden",
                        resource(LocalInterviewMeetupDocs.applicantsForbidden())
                ));
    }

    @Test
    @DisplayName("PATCH /api/local-interview-meetups/:meetupId/participants/:participantId - 방장 승인 시 정원 증가, 정원 마감 시 초과 승인 차단 및 비방장 403")
    void reviewApplicant_approveCapacityAndPermissions() throws Exception {
        Instant now = Instant.now();
        LocalInterviewMeetup meetup = saveMeetup(hostUser, "정원 2명 소규모 모의면접", 37.5626, 126.9247,
                now.plus(2, ChronoUnit.DAYS), 2);
        UUID firstApplicantId = savePending(meetup, applicantUser).getId();
        UUID secondApplicantId = savePending(meetup, thirdUser).getId();

        // 1. 비방장 승인 시도 -> 403 FORBIDDEN
        mockMvc.perform(patch("/api/local-interview-meetups/{meetupId}/participants/{participantId}",
                        meetup.getId(), firstApplicantId)
                        .header("Authorization", applicantToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateMeetupParticipantStatusRequest(MeetupParticipationStatus.APPROVED))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"))
                .andDo(document("meetup-review-applicant-forbidden",
                        resource(LocalInterviewMeetupDocs.reviewApplicantForbidden())
                ));

        // 2. 방장이 첫 신청자 승인 -> currentParticipants 1 -> 2 (정원 도달)
        mockMvc.perform(patch("/api/local-interview-meetups/{meetupId}/participants/{participantId}",
                        meetup.getId(), firstApplicantId)
                        .header("Authorization", hostToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateMeetupParticipantStatusRequest(MeetupParticipationStatus.APPROVED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andDo(document("meetup-review-applicant",
                        resource(LocalInterviewMeetupDocs.reviewApplicantSuccess())
                ));

        assertThat(meetupRepository.findById(meetup.getId()).orElseThrow().getCurrentParticipants()).isEqualTo(2);

        // 3. 정원이 가득 찬 상태에서 두 번째 신청자 추가 승인 시도 -> 400 VALIDATION_ERROR
        mockMvc.perform(patch("/api/local-interview-meetups/{meetupId}/participants/{participantId}",
                        meetup.getId(), secondApplicantId)
                        .header("Authorization", hostToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateMeetupParticipantStatusRequest(MeetupParticipationStatus.APPROVED))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andDo(document("meetup-review-applicant-full",
                        resource(LocalInterviewMeetupDocs.reviewApplicantFull())
                ));

        // 4. 거절(REJECTED)은 정원이 찬 상태에서도 정상 처리 가능
        mockMvc.perform(patch("/api/local-interview-meetups/{meetupId}/participants/{participantId}",
                        meetup.getId(), secondApplicantId)
                        .header("Authorization", hostToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateMeetupParticipantStatusRequest(MeetupParticipationStatus.REJECTED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }
}
