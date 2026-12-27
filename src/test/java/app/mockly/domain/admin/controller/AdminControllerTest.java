package app.mockly.domain.admin.controller;

import app.mockly.domain.admin.controller.docs.AdminDocs;
import app.mockly.domain.admin.entity.AdminAction;
import app.mockly.domain.admin.entity.AdminActionType;
import app.mockly.domain.admin.repository.AdminActionRepository;
import app.mockly.domain.auth.entity.OAuth2Provider;
import app.mockly.domain.auth.entity.User;
import app.mockly.domain.auth.entity.UserRole;
import app.mockly.domain.meetup.MeetupApiTestSupport;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.entity.MeetupParticipationStatus;
import app.mockly.domain.meetup.entity.MeetupReport;
import app.mockly.domain.meetup.entity.MeetupReportReason;
import app.mockly.domain.meetup.entity.MeetupReportStatus;
import app.mockly.domain.meetup.repository.MeetupReportRepository;
import app.mockly.domain.meetup.service.MeetupParticipationService;
import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static com.epages.restdocs.apispec.MockMvcRestDocumentationWrapper.document;
import static com.epages.restdocs.apispec.ResourceDocumentation.resource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminControllerTest extends MeetupApiTestSupport {

    @Autowired
    private MeetupReportRepository reportRepository;

    @Autowired
    private AdminActionRepository actionRepository;

    @Autowired
    private MeetupParticipationService participationService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User admin;
    private String adminToken;

    @BeforeEach
    void setUpAdmin() {
        admin = userRepository.saveAndFlush(User.builder()
                .email("admin@mockly.app")
                .name("관리자")
                .provider(OAuth2Provider.GOOGLE)
                .providerId("google-admin")
                .role(UserRole.ADMIN)
                .build());
        adminToken = tokenOf(admin);
    }

    @Test
    @DisplayName("일반 사용자는 403, 로그인하지 않으면 401")
    void adminApi_requiresAdminRole() throws Exception {
        getReports(hostToken, null)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"))
                .andDo(document("admin-reports-forbidden",
                        resource(AdminDocs.reportsForbidden())
                ));
        mockMvc.perform(get("/api/admin/reports"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("TOKEN_REQUIRED"));
        mockMvc.perform(get("/api/admin/no-such-page").header("Authorization", hostToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DB에서 권한을 빼면 이미 받은 토큰으로도 바로 막힌다")
    void adminApi_revokedRole_isBlockedImmediately() throws Exception {
        getReports(adminToken, null).andExpect(status().isOk());

        jdbcTemplate.update("UPDATE users SET role = 'USER' WHERE id = ?", admin.getId());

        getReports(adminToken, null).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("탈퇴한 관리자는 토큰이 남아 있어도 관리자 API를 쓸 수 없다")
    void adminApi_withdrawnAdmin_isBlocked() throws Exception {
        withdraw(admin, adminToken).andExpect(status().isOk());

        getReports(adminToken, null).andExpect(status().isForbidden());
        assertThat(admin.getRole()).isEqualTo(UserRole.USER);
    }

    @Test
    @DisplayName("신고 목록: 오래된 순으로, 같은 대상을 신고한 사람 수와 신고된 때의 정보를 함께 보낸다")
    void getReports_success() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetupParticipant host = recordOf(meetup, hostUser);
        LocalInterviewMeetupParticipant applicant = savePending(meetup, applicantUser);
        saveReport(MeetupReport.ofParticipant(applicant, hostUser, MeetupReportReason.HARASSMENT, "욕설을 보냈어요."));
        saveReport(MeetupReport.ofParticipant(host, thirdUser, MeetupReportReason.SCAM, null));
        saveReport(MeetupReport.ofParticipant(host, thirdUser, MeetupReportReason.SCAM, "또 요구했어요."));
        saveReport(MeetupReport.ofParticipant(host, applicantUser, MeetupReportReason.SPAM, null));
        saveReport(MeetupReport.ofMeetup(meetup, thirdUser, MeetupReportReason.SAFETY, null));

        getReports(adminToken, "RECEIVED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reports.length()").value(5))
                .andExpect(jsonPath("$.data.reports[0].reason").value("HARASSMENT"))
                .andExpect(jsonPath("$.data.reports[0].detail").value("욕설을 보냈어요."))
                .andExpect(jsonPath("$.data.reports[0].status").value("RECEIVED"))
                .andExpect(jsonPath("$.data.reports[0].reporterUserId").value(hostUser.getId().toString()))
                .andExpect(jsonPath("$.data.reports[0].reporterCount").value(1))
                .andExpect(jsonPath("$.data.reports[0].meetup.meetupId").value(meetup.getId().toString()))
                .andExpect(jsonPath("$.data.reports[0].meetup.title").value("연남동 모의면접"))
                .andExpect(jsonPath("$.data.reports[0].meetup.hostUserId").value(hostUser.getId().toString()))
                .andExpect(jsonPath("$.data.reports[0].meetup.isHidden").value(false))
                .andExpect(jsonPath("$.data.reports[0].reportedUser.userId").value(applicantUser.getId().toString()))
                .andExpect(jsonPath("$.data.reports[0].reportedUser.nickname").value("신청자나무"))
                .andExpect(jsonPath("$.data.reports[0].reportedUser.message").value("함께 연습하고 싶습니다."))
                .andExpect(jsonPath("$.data.reports[0].reportedUser.isSuspended").value(false))
                .andExpect(jsonPath("$.data.reports[1].reporterCount").value(2))
                .andExpect(jsonPath("$.data.reports[3].reporterCount").value(2))
                .andExpect(jsonPath("$.data.reports[4].reason").value("SAFETY"))
                .andExpect(jsonPath("$.data.reports[4].reportedUser").value(nullValue()))
                .andExpect(jsonPath("$.data.reports[4].reporterCount").value(1))
                .andExpect(jsonPath("$.data.pagination.totalElements").value(5))
                .andDo(document("admin-reports",
                        resource(AdminDocs.reportsSuccess())
                ));
    }

    @Test
    @DisplayName("신고 처리: 결과를 기록하면 상태별 목록이 나뉘고, 누가 무엇을 처리했는지 남는다. 같은 상태로 다시 보내면 남지 않는다")
    void updateReport_success() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        MeetupReport report = saveReport(MeetupReport.ofMeetup(meetup, thirdUser, MeetupReportReason.SPAM, null));
        saveReport(MeetupReport.ofMeetup(meetup, applicantUser, MeetupReportReason.SPAM, null));

        updateReport(report.getId(), "{\"status\": \"RESOLVED\", \"note\": \"모임을 숨김\"}")
                .andExpect(status().isOk())
                .andDo(document("admin-report-update",
                        resource(AdminDocs.updateReportSuccess())
                ));
        updateReport(report.getId(), "{\"status\": \"RESOLVED\"}").andExpect(status().isOk());

        getReports(adminToken, "RESOLVED").andExpect(jsonPath("$.data.reports.length()").value(1));
        getReports(adminToken, "RECEIVED").andExpect(jsonPath("$.data.reports.length()").value(1));
        getReports(adminToken, null).andExpect(jsonPath("$.data.reports.length()").value(2));
        assertThat(report.getStatus()).isEqualTo(MeetupReportStatus.RESOLVED);
        assertThat(actionRepository.findAll())
                .extracting(AdminAction::getAdminId, AdminAction::getType, AdminAction::getTargetId, AdminAction::getNote)
                .containsExactly(tuple(admin.getId(), AdminActionType.REPORT_RESOLVED, report.getId(), "모임을 숨김"));
    }

    @Test
    @DisplayName("모임 숨기기: 모르는 사람에게는 사라지고, 방장과 신청하거나 참여한 사람에게는 취소된 모임으로 보이며, 되돌리면 다시 보인다")
    void updateMeetup_hideAndRestore() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        saveApproved(meetup, applicantUser);

        updateMeetup(meetup.getId(), "{\"hidden\": true, \"note\": \"금전 요구\"}")
                .andExpect(status().isOk())
                .andDo(document("admin-meetup-update",
                        resource(AdminDocs.updateMeetupSuccess())
                ));
        updateMeetup(meetup.getId(), "{\"hidden\": true}").andExpect(status().isOk());

        search(thirdToken).andExpect(jsonPath("$.data.meetups.length()").value(0));
        for (ResultActions hidden : new ResultActions[]{
                detail(meetup, thirdToken), join(meetup, thirdToken), report(meetup, thirdToken, null, "SCAM", null)}) {
            hidden.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.message").value("모임을 찾을 수 없습니다."));
        }
        for (String member : new String[]{hostToken, applicantToken}) {
            detail(meetup, member)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.isCancelled").value(true));
            myMeetups(member).andExpect(jsonPath("$.data.meetups[0].isCancelled").value(true));
        }

        updateMeetup(meetup.getId(), "{\"hidden\": false}").andExpect(status().isOk());

        search(thirdToken).andExpect(jsonPath("$.data.meetups.length()").value(1));
        detail(meetup, applicantToken).andExpect(jsonPath("$.data.isCancelled").value(false));
        assertThat(actionRepository.findAll())
                .extracting(AdminAction::getType, AdminAction::getNote)
                .containsExactly(
                        tuple(AdminActionType.MEETUP_HIDDEN, "금전 요구"),
                        tuple(AdminActionType.MEETUP_RESTORED, null));
    }

    @Test
    @DisplayName("숨긴 모임: 취소된 모임처럼 아무것도 바꿀 수 없지만, 신청하거나 참여한 사람은 신고할 수 있고 방장은 정말로 취소할 수 있다")
    void hiddenMeetup_members() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        saveApproved(meetup, applicantUser);
        savePending(meetup, thirdUser);
        leave(meetup, thirdToken).andExpect(status().isOk());
        LocalInterviewMeetupParticipant pending = savePending(meetup, saveUser("pending", "대기중", "DESIGNER", null, 1));

        updateMeetup(meetup.getId(), "{\"hidden\": true}").andExpect(status().isOk());

        myMeetups(hostToken).andExpect(jsonPath("$.data.meetups[0].pendingApplicantCount").value(0));
        for (ResultActions refused : new ResultActions[]{
                review(meetup, pending.getId(), "APPROVED"), review(meetup, pending.getId(), "REJECTED"),
                leave(meetup, applicantToken), join(meetup, thirdToken)}) {
            refused.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("취소된 모임입니다."));
        }
        report(meetup, applicantToken, recordOf(meetup, hostUser).getId(), "SCAM", null).andExpect(status().isOk());
        report(meetup, thirdToken, null, "SCAM", null).andExpect(status().isOk());
        report(meetup, hostToken, pending.getId(), "HARASSMENT", null).andExpect(status().isOk());
        assertThat(reportRepository.count()).isEqualTo(3);

        cancel(meetup, hostToken).andExpect(status().isOk());
        updateMeetup(meetup.getId(), "{\"hidden\": false}").andExpect(status().isOk());
        detail(meetup, applicantToken).andExpect(jsonPath("$.data.isCancelled").value(true));
    }

    @Test
    @DisplayName("이용 정지: 동네면접만 막히고 예정된 모임과 참여가 취소된다. 풀면 다시 쓸 수 있지만 취소된 것은 돌아오지 않는다")
    void updateUser_suspendAndRestore() throws Exception {
        LocalInterviewMeetup mine = saveMeetup("정지될 사람의 모임");
        LocalInterviewMeetup joined = saveMeetup(
                applicantUser, "참여한 모임", LATITUDE, LONGITUDE, mine.getStartsAt(), 4);
        LocalInterviewMeetupParticipant record = saveApproved(joined, hostUser);

        updateUser(hostUser.getId(), "{\"localInterviewSuspended\": true, \"note\": \"욕설 신고 3건\"}")
                .andExpect(status().isOk())
                .andDo(document("admin-user-update",
                        resource(AdminDocs.updateUserSuccess())
                ));
        updateUser(hostUser.getId(), "{\"localInterviewSuspended\": true}").andExpect(status().isOk());

        for (ResultActions blocked : new ResultActions[]{
                search(hostToken), myMeetups(hostToken), create(createRequest(), hostToken), join(joined, hostToken)}) {
            blocked.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error").value("LOCAL_INTERVIEW_SUSPENDED"));
        }
        mockMvc.perform(get("/api/interviews").header("Authorization", hostToken))
                .andExpect(jsonPath("$.error").value(not("LOCAL_INTERVIEW_SUSPENDED")));
        mockMvc.perform(get("/api/users/me/blocks").header("Authorization", hostToken)).andExpect(status().isOk());
        assertThat(mine.isCancelled()).isTrue();
        assertThat(record.getStatus()).isEqualTo(MeetupParticipationStatus.CANCELLED);
        assertThat(joined.getCurrentParticipants()).isEqualTo(1);

        updateUser(hostUser.getId(), "{\"localInterviewSuspended\": false}").andExpect(status().isOk());

        search(hostToken).andExpect(status().isOk());
        assertThat(mine.isCancelled()).isTrue();
        assertThat(actionRepository.findAll())
                .extracting(AdminAction::getType, AdminAction::getTargetId, AdminAction::getNote)
                .containsExactly(
                        tuple(AdminActionType.USER_SUSPENDED, hostUser.getId(), "욕설 신고 3건"),
                        tuple(AdminActionType.USER_UNSUSPENDED, hostUser.getId(), null));
    }

    @Test
    @DisplayName("숨긴 동안 방장이 차단했거나 이용이 정지된 사람은 모임을 되돌려도 확정된 자리로 돌아오지 않는다")
    void hiddenMeetup_blockedOrSuspendedMember_doesNotComeBack() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetupParticipant blocked = saveApproved(meetup, applicantUser);
        saveApproved(meetup, thirdUser);
        updateMeetup(meetup.getId(), "{\"hidden\": true}").andExpect(status().isOk());

        block(blocked, hostToken).andExpect(status().isOk());
        updateUser(thirdUser.getId(), "{\"localInterviewSuspended\": true}").andExpect(status().isOk());
        updateMeetup(meetup.getId(), "{\"hidden\": false}").andExpect(status().isOk());

        detail(meetup, applicantToken)
                .andExpect(jsonPath("$.data.myParticipationStatus").value("REJECTED"))
                .andExpect(jsonPath("$.data.placeName").value(nullValue()))
                .andExpect(jsonPath("$.data.currentParticipants").value(1));
        assertThat(recordOf(meetup, thirdUser).getStatus()).isEqualTo(MeetupParticipationStatus.CANCELLED);
    }

    @Test
    @DisplayName("정지된 사람이 탈퇴하면 정지가 아니라 없는 계정으로 답한다 (404 USER_NOT_FOUND)")
    void suspendedUser_afterWithdrawal_isNotFound() throws Exception {
        updateUser(applicantUser.getId(), "{\"localInterviewSuspended\": true}").andExpect(status().isOk());
        withdraw(applicantUser, applicantToken).andExpect(status().isOk());

        search(applicantToken)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("USER_NOT_FOUND"));
    }

    @Test
    @DisplayName("정지되는 순간에 이미 들어온 신청도 받지 않는다")
    void suspendedUser_requestInFlight_isRefused() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        updateUser(applicantUser.getId(), "{\"localInterviewSuspended\": true}").andExpect(status().isOk());

        assertThatThrownBy(() -> participationService.joinMeetup(applicantUser.getId(), meetup.getId(), null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getStatusCode())
                .isEqualTo(ApiStatusCode.LOCAL_INTERVIEW_SUSPENDED);
    }

    @Test
    @DisplayName("이용 정지와 동시에 끝난 프로필 수정이 정지를 되돌리지 않는다")
    void suspendedUser_concurrentProfileUpdate_keepsSuspension() throws Exception {
        jdbcTemplate.update(
                "UPDATE users SET local_interview_suspended_at = CURRENT_TIMESTAMP WHERE id = ?", hostUser.getId());
        assertThat(hostUser.getLocalInterviewSuspendedAt()).as("정지 전에 읽은 상태").isNull();

        mockMvc.perform(patch("/api/users/me")
                        .header("Authorization", hostToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"새이름\", \"jobCategory\": \"DESIGNER\", \"experienceYears\": 5}"))
                .andExpect(status().isOk());
        userRepository.flush();

        assertThat(jdbcTemplate.queryForMap(
                "SELECT name, local_interview_suspended_at AS suspended_at FROM users WHERE id = ?", hostUser.getId()))
                .containsEntry("name", "새이름")
                .extractingByKey("suspended_at").isNotNull();
    }

    @ParameterizedTest(name = "page={0}, size={1}")
    @CsvSource({"0, 20", "1, 0", "1, 101", "2147483647, 100"})
    @DisplayName("신고 목록: 범위를 벗어난 페이지는 500이 아니라 400")
    void getReports_invalidPage(String page, String size) throws Exception {
        mockMvc.perform(get("/api/admin/reports")
                        .header("Authorization", adminToken)
                        .param("page", page)
                        .param("size", size))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("없는 신고·모임·사용자는 404, 필수 값이 빠지면 400")
    void update_invalid() throws Exception {
        UUID unknown = UUID.randomUUID();

        updateReport(unknown, "{\"status\": \"RESOLVED\"}").andExpect(status().isNotFound());
        updateMeetup(unknown, "{\"hidden\": true}").andExpect(status().isNotFound());
        updateUser(unknown, "{\"localInterviewSuspended\": true}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("USER_NOT_FOUND"));
        for (ResultActions invalid : new ResultActions[]{
                updateReport(unknown, "{}"), updateMeetup(unknown, "{}"), updateUser(unknown, "{}"),
                getReports(adminToken, "NO_SUCH_STATUS")}) {
            invalid.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
        }
        assertThat(actionRepository.count()).isZero();
    }

    /** 신고한 시각을 1초씩 띄운다. 시계가 1ms 단위인 컴퓨터에서는 잇달아 저장한 신고의 시각이 같아져 순서가 섞인다. */
    private MeetupReport saveReport(MeetupReport report) {
        MeetupReport saved = reportRepository.saveAndFlush(report);
        jdbcTemplate.update("UPDATE meetup_report SET created_at = ? WHERE id = ?",
                Timestamp.from(Instant.now().plusSeconds(reportRepository.count())), saved.getId());
        return saved;
    }

    private ResultActions getReports(String token, String reportStatus) throws Exception {
        var request = get("/api/admin/reports").header("Authorization", token);
        return mockMvc.perform(reportStatus == null ? request : request.param("status", reportStatus));
    }

    private ResultActions updateReport(UUID reportId, String body) throws Exception {
        return update("/api/admin/reports/{reportId}", reportId, body);
    }

    private ResultActions updateMeetup(UUID meetupId, String body) throws Exception {
        return update("/api/admin/meetups/{meetupId}", meetupId, body);
    }

    private ResultActions updateUser(UUID userId, String body) throws Exception {
        return update("/api/admin/users/{userId}", userId, body);
    }

    private ResultActions update(String path, UUID id, String body) throws Exception {
        return mockMvc.perform(patch(path, id)
                .header("Authorization", adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
