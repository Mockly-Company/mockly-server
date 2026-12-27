package app.mockly.domain.meetup;

import app.mockly.domain.auth.entity.OAuth2Provider;
import app.mockly.domain.auth.entity.User;
import app.mockly.domain.auth.repository.UserRepository;
import app.mockly.domain.auth.service.JwtService;
import app.mockly.domain.auth.service.TokenBlacklistService;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.entity.MeetupExperienceLevel;
import app.mockly.domain.meetup.entity.MeetupInterviewType;
import app.mockly.domain.meetup.entity.MeetupJobCategory;
import app.mockly.domain.meetup.entity.MeetupJobRole;
import app.mockly.domain.meetup.entity.MeetupLocationStatus;
import app.mockly.domain.meetup.entity.MeetupMeetingType;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupParticipantRepository;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.restdocs.AutoConfigureRestDocs;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.delete;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.patch;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post;

/** 동네면접 API 테스트가 함께 쓰는 사용자 세 명과 모임. */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureRestDocs
@Transactional
public abstract class MeetupApiTestSupport {

    protected static final double LATITUDE = 37.5626;
    protected static final double LONGITUDE = 126.9247;
    /** 북쪽으로 약 300m */
    private static final double ROUGH_OFFSET_DEGREES = 0.0027;

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JwtService jwtService;

    @MockitoBean
    protected TokenBlacklistService tokenBlacklistService;

    @Autowired
    protected UserRepository userRepository;

    @Autowired
    protected LocalInterviewMeetupRepository meetupRepository;

    @Autowired
    protected LocalInterviewMeetupParticipantRepository participantRepository;

    protected User hostUser;
    protected String hostToken;
    protected User applicantUser;
    protected String applicantToken;
    protected User thirdUser;
    protected String thirdToken;

    @BeforeEach
    void setUpUsers() {
        given(tokenBlacklistService.isBlacklisted(anyString())).willReturn(false);

        hostUser = saveUser("host", "방장메이트", "DEVELOPER", "BACKEND", 5);
        hostToken = tokenOf(hostUser);
        applicantUser = saveUser("applicant", "신청자나무", "DEVELOPER", "FRONTEND", 2);
        applicantToken = tokenOf(applicantUser);
        thirdUser = saveUser("third", "세번째지원자", "DEVELOPER", "AI_ML", 0);
        thirdToken = tokenOf(thirdUser);
    }

    protected User saveUser(String key, String nickname, String jobCategory, String jobRole, Integer experienceYears) {
        return userRepository.save(User.builder()
                .email(key + "@mockly.app")
                .name(nickname)
                .provider(OAuth2Provider.GOOGLE)
                .providerId("google-" + key)
                .jobCategory(jobCategory)
                .jobRole(jobRole)
                .experienceYears(experienceYears)
                .build());
    }

    protected String tokenOf(User user) {
        return "Bearer " + jwtService.generateAccessToken(user.getId());
    }

    protected LocalInterviewMeetup saveMeetup(String title) {
        return saveMeetup(hostUser, title, LATITUDE, LONGITUDE, Instant.now().plus(2, ChronoUnit.DAYS), 4);
    }

    protected LocalInterviewMeetup saveMeetup(
            User host,
            String title,
            double latitude,
            double longitude,
            Instant startsAt,
            int maxParticipants
    ) {
        LocalInterviewMeetup meetup = meetupRepository.saveAndFlush(LocalInterviewMeetup.builder()
                .host(host)
                .title(title)
                .description("모의면접 스터디 설명입니다.")
                .jobCategory(MeetupJobCategory.DEVELOPER)
                .jobRole(MeetupJobRole.BACKEND)
                .interviewType(MeetupInterviewType.TECHNICAL)
                .experienceLevel(MeetupExperienceLevel.JUNIOR)
                .locationStatus(MeetupLocationStatus.PLACE_CONFIRMED)
                .meetingType(MeetupMeetingType.OFFLINE)
                .placeName("연남동 스터디카페")
                .addressLabel("연남동")
                .fullAddress("서울 마포구 동교로 240 3층 302호")
                .latitude(latitude)
                .longitude(longitude)
                .approximateLatitude(latitude + ROUGH_OFFSET_DEGREES)
                .approximateLongitude(longitude)
                .startsAt(startsAt)
                .endsAt(startsAt.plus(90, ChronoUnit.MINUTES))
                .recruitDeadline(startsAt.minus(1, ChronoUnit.HOURS))
                .currentParticipants(1)
                .maxParticipants(maxParticipants)
                .build());
        participantRepository.saveAndFlush(
                LocalInterviewMeetupParticipant.createHost(meetup, host, profileOf(host), Instant.now())
        );
        return meetup;
    }

    protected LocalInterviewMeetupParticipant savePending(LocalInterviewMeetup meetup, User user) {
        return participantRepository.saveAndFlush(
                LocalInterviewMeetupParticipant.createApplicant(
                        meetup, user, "함께 연습하고 싶습니다.", profileOf(user), Instant.now())
        );
    }

    protected LocalInterviewMeetupParticipant saveApproved(LocalInterviewMeetup meetup, User user) {
        LocalInterviewMeetupParticipant participant = savePending(meetup, user);
        participant.approve(Instant.now());
        return participantRepository.saveAndFlush(participant);
    }

    /** 만들기 요청의 기본값. 테스트마다 확인할 필드만 바꾼다. */
    protected ObjectNode createRequest() {
        Instant startsAt = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        return objectMapper.createObjectNode()
                .put("title", "강남역 주니어 백엔드 모의면접")
                .put("description", "Spring Boot, JPA 기술 질문 위주로 90분간 진행합니다.")
                .put("jobCategory", "DEVELOPER")
                .put("jobRole", "BACKEND")
                .put("interviewType", "TECHNICAL")
                .put("experienceLevel", "JUNIOR")
                .put("locationStatus", "PLACE_CONFIRMED")
                .put("meetingType", "OFFLINE")
                .put("placeName", "강남역 스터디룸 A")
                .put("addressLabel", "역삼동")
                .put("fullAddress", "서울 강남구 테헤란로 101 4층")
                .put("latitude", 37.4980)
                .put("longitude", 127.0276)
                .put("startsAt", startsAt.toString())
                .put("endsAt", startsAt.plus(90, ChronoUnit.MINUTES).toString())
                .put("recruitDeadline", startsAt.minus(6, ChronoUnit.HOURS).toString())
                .put("maxParticipants", 4);
    }

    protected ResultActions create(ObjectNode request, String token) throws Exception {
        return mockMvc.perform(post("/api/local-interview-meetups")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(request.toString()));
    }

    protected ResultActions join(LocalInterviewMeetup meetup, String token) throws Exception {
        return mockMvc.perform(post("/api/local-interview-meetups/{meetupId}/participants", meetup.getId())
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\": \"함께 연습하고 싶습니다.\"}"));
    }

    protected ResultActions search(String token) throws Exception {
        return mockMvc.perform(get("/api/local-interview-meetups")
                .header("Authorization", token)
                .param("latitude", String.valueOf(LATITUDE))
                .param("longitude", String.valueOf(LONGITUDE)));
    }

    protected ResultActions detail(LocalInterviewMeetup meetup, String token) throws Exception {
        return mockMvc.perform(get("/api/local-interview-meetups/{meetupId}", meetup.getId())
                .header("Authorization", token));
    }

    protected ResultActions myMeetups(String token) throws Exception {
        return mockMvc.perform(get("/api/local-interview-meetups/me").header("Authorization", token));
    }

    protected ResultActions cancel(LocalInterviewMeetup meetup, String token) throws Exception {
        return mockMvc.perform(delete("/api/local-interview-meetups/{meetupId}", meetup.getId())
                .header("Authorization", token));
    }

    protected ResultActions leave(LocalInterviewMeetup meetup, String token) throws Exception {
        return mockMvc.perform(delete("/api/local-interview-meetups/{meetupId}/participants/me", meetup.getId())
                .header("Authorization", token));
    }

    protected ResultActions review(LocalInterviewMeetup meetup, UUID participantId, String result) throws Exception {
        return mockMvc.perform(patch("/api/local-interview-meetups/{meetupId}/participants/{participantId}",
                meetup.getId(), participantId)
                .header("Authorization", hostToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\": \"" + result + "\"}"));
    }

    protected ResultActions report(
            LocalInterviewMeetup meetup, String token, UUID participantId, String reason, String detail) throws Exception {
        String participantIdJson = participantId == null ? "null" : "\"" + participantId + "\"";
        return reportWith(meetup.getId(), token, participantIdJson, "\"" + reason + "\"", detail);
    }

    protected ResultActions reportWith(
            Object meetupId, String token, String participantIdJson, String reasonJson, String detail) throws Exception {
        String detailJson = detail == null ? "null" : objectMapper.writeValueAsString(detail);
        return mockMvc.perform(post("/api/local-interview-meetups/{meetupId}/reports", meetupId)
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"participantId\": " + participantIdJson
                        + ", \"reason\": " + reasonJson
                        + ", \"detail\": " + detailJson + "}"));
    }

    protected ResultActions block(LocalInterviewMeetupParticipant target, String token) throws Exception {
        return blockWith("\"" + target.getId() + "\"", token);
    }

    protected ResultActions blockWith(String participantIdJson, String token) throws Exception {
        return mockMvc.perform(post("/api/users/me/blocks")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"participantId\": " + participantIdJson + "}"));
    }

    protected ResultActions withdraw(User user, String token) throws Exception {
        return mockMvc.perform(delete("/api/users/{userId}", user.getId()).header("Authorization", token));
    }

    protected LocalInterviewMeetupParticipant recordOf(LocalInterviewMeetup meetup, User user) {
        return participantRepository.findByMeetupIdAndUserId(meetup.getId(), user.getId()).orElseThrow();
    }

    private LocalInterviewMeetupParticipant.ProfileSnapshot profileOf(User user) {
        return LocalInterviewMeetupParticipant.ProfileSnapshot.from(user).orElseThrow();
    }
}
