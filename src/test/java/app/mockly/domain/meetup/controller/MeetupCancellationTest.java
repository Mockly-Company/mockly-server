package app.mockly.domain.meetup.controller;

import app.mockly.domain.auth.entity.User;
import app.mockly.domain.meetup.MeetupApiTestSupport;
import app.mockly.domain.meetup.controller.docs.LocalInterviewMeetupDocs;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.entity.MeetupParticipationStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static com.epages.restdocs.apispec.MockMvcRestDocumentationWrapper.document;
import static com.epages.restdocs.apispec.ResourceDocumentation.resource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MeetupCancellationTest extends MeetupApiTestSupport {

    @Test
    @DisplayName("방장이 취소하면 검색에서 빠지고, 확정된 사람의 상세와 내 모임에는 취소된 모임으로 남는다")
    void cancel_success() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        saveApproved(meetup, applicantUser);
        savePending(meetup, thirdUser);
        search(applicantToken).andExpect(jsonPath("$.data.meetups.length()").value(1));
        detail(meetup, applicantToken).andExpect(jsonPath("$.data.isCancelled").value(false));

        cancel(meetup, hostToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andDo(document("meetup-cancel",
                        resource(LocalInterviewMeetupDocs.cancelSuccess())
                ));

        search(applicantToken).andExpect(jsonPath("$.data.meetups.length()").value(0));
        detail(meetup, applicantToken)
                .andExpect(jsonPath("$.data.isCancelled").value(true))
                .andExpect(jsonPath("$.data.myParticipationStatus").value("APPROVED"));
        myMeetups(applicantToken)
                .andExpect(jsonPath("$.data.meetups[0].isCancelled").value(true))
                .andExpect(jsonPath("$.data.meetups[0].myParticipationStatus").value("APPROVED"));
        myMeetups(hostToken)
                .andExpect(jsonPath("$.data.meetups[0].isCancelled").value(true))
                .andExpect(jsonPath("$.data.meetups[0].pendingApplicantCount").value(0));
    }

    @Test
    @DisplayName("이미 취소한 모임을 다시 취소해도 성공하고 처음 취소한 시각은 바뀌지 않는다")
    void cancel_twice() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        cancel(meetup, hostToken).andExpect(status().isOk());
        Instant cancelledAt = meetup.getCancelledAt();

        cancel(meetup, hostToken).andExpect(status().isOk());

        assertThat(meetup.getCancelledAt()).isNotNull().isEqualTo(cancelledAt);
    }

    @Test
    @DisplayName("방장이 아니면 확정된 사람도 취소할 수 없다 (403)")
    void cancel_notHost_returnsForbidden() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        saveApproved(meetup, applicantUser);

        cancel(meetup, applicantToken)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("FORBIDDEN"))
                .andDo(document("meetup-cancel-forbidden",
                        resource(LocalInterviewMeetupDocs.cancelForbidden())
                ));
        assertThat(meetup.isCancelled()).isFalse();
    }

    @Test
    @DisplayName("이미 시작한 모임은 취소할 수 없다 (400)")
    void cancel_started_returnsBadRequest() throws Exception {
        LocalInterviewMeetup meetup = saveStartedMeetup();

        cancel(meetup, hostToken)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"))
                .andDo(document("meetup-cancel-started",
                        resource(LocalInterviewMeetupDocs.cancelStarted())
                ));
        assertThat(meetup.isCancelled()).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"취소된 모임", "시작한 모임"})
    @DisplayName("취소됐거나 시작한 모임에서는 신청·승인·거절·참여 취소를 할 수 없고 기록이 그대로 남는다")
    void closedMeetup_cannotBeChanged(String title) throws Exception {
        boolean cancelled = title.equals("취소된 모임");
        LocalInterviewMeetup meetup = cancelled ? saveMeetup(title) : saveStartedMeetup();
        LocalInterviewMeetupParticipant approved = saveApproved(meetup, applicantUser);
        LocalInterviewMeetupParticipant pending = savePending(meetup, thirdUser);
        if (cancelled) {
            cancel(meetup, hostToken).andExpect(status().isOk());
        }
        String newcomerToken = tokenOf(saveUser("newcomer", "새사람", "DESIGNER", null, 1));

        assertRefused(join(meetup, newcomerToken));
        assertRefused(review(meetup, pending.getId(), "APPROVED"));
        assertRefused(review(meetup, pending.getId(), "REJECTED"));
        assertRefused(leave(meetup, applicantToken));

        assertThat(approved.getStatus()).isEqualTo(MeetupParticipationStatus.APPROVED);
        assertThat(pending.getStatus()).isEqualTo(MeetupParticipationStatus.PENDING);
        assertThat(meetup.getCurrentParticipants()).isEqualTo(2);
    }

    @Test
    @DisplayName("탈퇴하면 예정된 내 모임은 취소되고, 신청하거나 확정된 모임에서는 빠지며, 지난 모임의 기록은 남는다")
    void withdrawal_leavesUpcomingMeetupsOnly() throws Exception {
        LocalInterviewMeetup mine = saveMeetup("내 모임");
        LocalInterviewMeetup approvedIn = saveMeetup(applicantUser, "확정된 모임", LATITUDE, LONGITUDE, mine.getStartsAt(), 4);
        LocalInterviewMeetupParticipant approved = saveApproved(approvedIn, hostUser);
        LocalInterviewMeetup pendingIn = saveMeetup(thirdUser, "신청한 모임", LATITUDE, LONGITUDE, mine.getStartsAt(), 4);
        LocalInterviewMeetupParticipant pending = savePending(pendingIn, hostUser);
        LocalInterviewMeetup past = saveMeetup(
                applicantUser, "지난 모임", LATITUDE, LONGITUDE, Instant.now().minus(3, ChronoUnit.DAYS), 4);
        LocalInterviewMeetupParticipant attended = saveApproved(past, hostUser);

        withdraw(hostUser, hostToken).andExpect(status().isOk());

        assertThat(mine.isCancelled()).isTrue();
        assertThat(approvedIn.isCancelled()).isFalse();
        assertThat(approved.getStatus()).isEqualTo(MeetupParticipationStatus.CANCELLED);
        assertThat(approvedIn.getCurrentParticipants()).isEqualTo(1);
        assertThat(pending.getStatus()).isEqualTo(MeetupParticipationStatus.CANCELLED);
        assertThat(pendingIn.getCurrentParticipants()).isEqualTo(1);
        assertThat(attended.getStatus()).isEqualTo(MeetupParticipationStatus.APPROVED);
        assertThat(past.getCurrentParticipants()).isEqualTo(2);
        detail(past, applicantToken)
                .andExpect(jsonPath("$.data.participantSummaries[1].nickname").value(User.WITHDRAWN_USER_NAME));
    }

    @Test
    @DisplayName("탈퇴한 계정의 토큰이 다른 기기에 남아 있어도 동네면접을 쓸 수 없다 (404 USER_NOT_FOUND)")
    void withdrawnUser_isRefused() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetup past = saveMeetup(
                hostUser, "지난 모임", LATITUDE, LONGITUDE, Instant.now().minus(1, ChronoUnit.DAYS), 4);
        saveApproved(past, applicantUser);
        withdraw(applicantUser, applicantToken).andExpect(status().isOk());

        for (ResultActions refused : new ResultActions[]{
                create(createRequest(), applicantToken), join(meetup, applicantToken),
                search(applicantToken), myMeetups(applicantToken), detail(past, applicantToken),
                report(past, applicantToken, null, "SPAM", null)}) {
            refused.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error").value("USER_NOT_FOUND"));
        }
    }

    private LocalInterviewMeetup saveStartedMeetup() {
        return saveMeetup(hostUser, "시작한 모임", LATITUDE, LONGITUDE, Instant.now().minus(1, ChronoUnit.MINUTES), 4);
    }

    private void assertRefused(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
    }
}
