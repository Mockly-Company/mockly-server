package app.mockly.domain.meetup;

import app.mockly.domain.auth.entity.OAuth2Provider;
import app.mockly.domain.auth.entity.User;
import app.mockly.domain.auth.entity.UserRole;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.MeetupParticipationStatus;
import app.mockly.domain.meetup.repository.MeetupReportRepository;
import app.mockly.domain.meetup.repository.UserBlockRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.jdbc.JdbcTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 실제 서버처럼 요청마다 따로 커밋한다. 다른 API 테스트는 한 트랜잭션 안에서 돌아, 서비스에 트랜잭션이 빠져도 통과한다. */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MeetupFlowTest extends MeetupApiTestSupport {

    @Autowired
    private MeetupReportRepository reportRepository;

    @Autowired
    private UserBlockRepository blockRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void deleteCommitted() {
        JdbcTestUtils.deleteFromTables(jdbcTemplate, "admin_action", "meetup_report", "user_block",
                "location_usage_record", "local_interview_meetup_participant", "local_interview_meetup", "users");
    }

    @Test
    @DisplayName("모임을 열어 확정하고, 차단·신고·숨기기·정지·취소를 거쳐 탈퇴할 때까지 요청마다 커밋해도 이어진다")
    void fromCreationToWithdrawal() throws Exception {
        create(createRequest(), hostToken).andExpect(status().isCreated());
        LocalInterviewMeetup meetup = meetupRepository.findAll().getFirst();
        join(meetup, applicantToken).andExpect(status().isOk());
        join(meetup, thirdToken).andExpect(status().isOk());
        UUID applicantId = recordOf(meetup, applicantUser).getId();
        UUID thirdId = recordOf(meetup, thirdUser).getId();

        review(meetup, applicantId, "APPROVED").andExpect(status().isOk());
        detail(meetup, applicantToken).andExpect(jsonPath("$.data.placeName").value("강남역 스터디룸 A"));
        search(applicantToken).andExpect(status().isOk());

        send(HttpMethod.POST, "/api/users/me/blocks", hostToken, "{\"participantId\": \"" + applicantId + "\"}");
        detail(meetup, applicantToken)
                .andExpect(jsonPath("$.data.myParticipationStatus").value("REJECTED"))
                .andExpect(jsonPath("$.data.placeName").value(nullValue()))
                .andExpect(jsonPath("$.data.currentParticipants").value(1));
        report(meetup, applicantToken, recordOf(meetup, hostUser).getId(), "SCAM", null).andExpect(status().isOk());
        send(HttpMethod.DELETE, "/api/users/me/blocks/" + blockRepository.findAll().getFirst().getId(), hostToken, "");

        review(meetup, thirdId, "APPROVED").andExpect(status().isOk());
        leave(meetup, thirdToken).andExpect(status().isOk());
        join(meetup, thirdToken).andExpect(status().isOk());

        String adminToken = tokenOf(userRepository.save(User.builder()
                .email("admin@mockly.app")
                .name("관리자")
                .provider(OAuth2Provider.GOOGLE)
                .providerId("google-admin")
                .role(UserRole.ADMIN)
                .build()));
        send(HttpMethod.GET, "/api/admin/reports", adminToken, "")
                .andExpect(jsonPath("$.data.reports[0].reportedUser.nickname").value("방장메이트"));
        send(HttpMethod.PATCH, "/api/admin/reports/" + reportRepository.findAll().getFirst().getId(), adminToken,
                "{\"status\": \"RESOLVED\"}");
        send(HttpMethod.PATCH, "/api/admin/meetups/" + meetup.getId(), adminToken, "{\"hidden\": true}");
        myMeetups(thirdToken).andExpect(jsonPath("$.data.meetups[0].isCancelled").value(true));
        detail(meetup, thirdToken).andExpect(jsonPath("$.data.isCancelled").value(true));
        send(HttpMethod.PATCH, "/api/admin/meetups/" + meetup.getId(), adminToken, "{\"hidden\": false}");
        send(HttpMethod.PATCH, "/api/admin/users/" + thirdUser.getId(), adminToken, "{\"localInterviewSuspended\": true}");
        myMeetups(thirdToken).andExpect(status().isForbidden());
        assertThat(recordOf(meetup, thirdUser).getStatus()).isEqualTo(MeetupParticipationStatus.CANCELLED);

        create(createRequest(), hostToken).andExpect(status().isCreated());
        cancel(meetup, hostToken).andExpect(status().isOk());
        withdraw(hostUser, hostToken).andExpect(status().isOk());

        myMeetups(hostToken).andExpect(status().isNotFound());
        assertThat(meetupRepository.findAll()).hasSize(2).allSatisfy(closed -> {
            assertThat(closed.isCancelled()).isTrue();
            assertThat(closed.getCurrentParticipants()).isEqualTo(1);
        });
    }

    private ResultActions send(HttpMethod method, String path, String token, String body) throws Exception {
        return mockMvc.perform(request(method, path)
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk());
    }
}
