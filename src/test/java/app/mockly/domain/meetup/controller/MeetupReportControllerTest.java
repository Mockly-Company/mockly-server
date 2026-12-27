package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.MeetupApiTestSupport;
import app.mockly.domain.meetup.controller.docs.LocalInterviewMeetupDocs;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.entity.MeetupReport;
import app.mockly.domain.meetup.entity.MeetupReportReason;
import app.mockly.domain.meetup.entity.MeetupReportStatus;
import app.mockly.domain.meetup.repository.MeetupReportRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static com.epages.restdocs.apispec.MockMvcRestDocumentationWrapper.document;
import static com.epages.restdocs.apispec.ResourceDocumentation.resource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MeetupReportControllerTest extends MeetupApiTestSupport {

    @Autowired
    private MeetupReportRepository reportRepository;

    @Test
    @DisplayName("모임 신고: 참여하지 않은 사람도 볼 수 있는 모임을 신고할 수 있다")
    void reportMeetup_success() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");

        report(meetup, thirdToken, null, "SCAM", "  돈을 먼저 보내라고 해요.  ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andDo(document("meetup-report",
                        resource(LocalInterviewMeetupDocs.reportSuccess())
                ));

        MeetupReport report = reportRepository.findAll().getFirst();
        assertThat(report.getMeetup().getId()).isEqualTo(meetup.getId());
        assertThat(report.getReporter().getId()).isEqualTo(thirdUser.getId());
        assertThat(report.getReportedUser()).isNull();
        assertThat(report.getReason()).isEqualTo(MeetupReportReason.SCAM);
        assertThat(report.getDetail()).isEqualTo("돈을 먼저 보내라고 해요.");
        assertThat(report.getStatus()).isEqualTo(MeetupReportStatus.RECEIVED);
    }

    @Test
    @DisplayName("사람 신고: 방장이 신청자를 신고하면 그때의 닉네임과 신청 메시지가 함께 남는다")
    void reportApplicant_keepsEvidence() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetupParticipant applicant = savePending(meetup, applicantUser);

        report(meetup, hostToken, applicant.getId(), "HARASSMENT", null).andExpect(status().isOk());
        applicantUser.updateProfile("바꾼이름", "DESIGNER", null, 3);

        MeetupReport report = reportRepository.findAll().getFirst();
        assertThat(report.getReportedUser().getId()).isEqualTo(applicantUser.getId());
        assertThat(report.getReportedNickname()).isEqualTo("신청자나무");
        assertThat(report.getReportedMessage()).isEqualTo("함께 연습하고 싶습니다.");
    }

    @Test
    @DisplayName("사람 신고: 확정 전에는 방장만, 확정되면 다른 참여자도 신고할 수 있다. 신고할 수 없는 사람은 404")
    void reportPerson_followsRelation() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        UUID hostRecordId = recordOf(meetup, hostUser).getId();
        UUID approvedId = saveApproved(meetup, applicantUser).getId();

        report(meetup, thirdToken, hostRecordId, "SAFETY", null).andExpect(status().isOk());
        report(meetup, thirdToken, approvedId, "SAFETY", null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"))
                .andDo(document("meetup-report-not-found",
                        resource(LocalInterviewMeetupDocs.reportNotFound())
                ));

        saveApproved(meetup, thirdUser);
        report(meetup, thirdToken, approvedId, "SAFETY", null).andExpect(status().isOk());
    }

    @Test
    @DisplayName("없는 모임이나 다른 모임의 participantId로 신고하면 404")
    void report_unknownTarget_returnsNotFound() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetup other = saveMeetup("다른 모임");
        UUID foreignId = savePending(other, applicantUser).getId();

        reportWith(UUID.randomUUID(), hostToken, "null", "\"SPAM\"", null).andExpect(status().isNotFound());
        report(meetup, hostToken, foreignId, "SPAM", null).andExpect(status().isNotFound());
        assertThat(reportRepository.count()).isZero();
    }

    @Test
    @DisplayName("내 모임, 나 자신, 설명 없는 기타(OTHER), 500자를 넘는 설명은 400")
    void report_invalid_returnsBadRequest() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        UUID hostRecordId = recordOf(meetup, hostUser).getId();

        assertInvalid(report(meetup, hostToken, null, "SPAM", null));
        assertInvalid(report(meetup, hostToken, hostRecordId, "SPAM", null));
        assertInvalid(report(meetup, thirdToken, null, "SPAM", "가".repeat(501)));
        assertInvalid(report(meetup, thirdToken, null, "OTHER", "  "))
                .andDo(document("meetup-report-validation-error",
                        resource(LocalInterviewMeetupDocs.reportValidationError())
                ));
        assertThat(reportRepository.count()).isZero();
    }

    @Test
    @DisplayName("모르는 사유, 빠진 사유, 형식이 틀린 participantId와 meetupId는 500이 아니라 400")
    void report_malformed_returnsBadRequest() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");

        assertInvalid(reportWith(meetup.getId(), thirdToken, "null", "\"NO_SUCH_REASON\"", null));
        assertInvalid(reportWith(meetup.getId(), thirdToken, "null", "null", null));
        assertInvalid(reportWith(meetup.getId(), thirdToken, "\"not-a-uuid\"", "\"SPAM\"", null));
        assertInvalid(reportWith("not-a-uuid", thirdToken, "null", "\"SPAM\"", null));
    }

    @Test
    @DisplayName("같은 사람이 여러 번 신고해도 받는다")
    void report_repeated() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");

        report(meetup, thirdToken, null, "SPAM", null).andExpect(status().isOk());
        report(meetup, thirdToken, null, "SAFETY", null).andExpect(status().isOk());

        assertThat(reportRepository.count()).isEqualTo(2);
    }

    private ResultActions assertInvalid(ResultActions result) throws Exception {
        return result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    private ResultActions report(
            LocalInterviewMeetup meetup, String token, UUID participantId, String reason, String detail) throws Exception {
        String participantIdJson = participantId == null ? "null" : "\"" + participantId + "\"";
        return reportWith(meetup.getId(), token, participantIdJson, "\"" + reason + "\"", detail);
    }

    private ResultActions reportWith(
            Object meetupId, String token, String participantIdJson, String reasonJson, String detail) throws Exception {
        String detailJson = detail == null ? "null" : objectMapper.writeValueAsString(detail);
        return mockMvc.perform(post("/api/local-interview-meetups/{meetupId}/reports", meetupId)
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"participantId\": " + participantIdJson
                        + ", \"reason\": " + reasonJson
                        + ", \"detail\": " + detailJson + "}"));
    }
}
