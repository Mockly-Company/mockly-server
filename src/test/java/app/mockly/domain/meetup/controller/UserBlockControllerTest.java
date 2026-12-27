package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.MeetupApiTestSupport;
import app.mockly.domain.meetup.controller.docs.UserBlockDocs;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.entity.MeetupParticipationStatus;
import app.mockly.domain.meetup.repository.UserBlockRepository;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static com.epages.restdocs.apispec.MockMvcRestDocumentationWrapper.document;
import static com.epages.restdocs.apispec.ResourceDocumentation.resource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.delete;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get;
import static org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserBlockControllerTest extends MeetupApiTestSupport {

    @Autowired
    private UserBlockRepository blockRepository;

    @Test
    @DisplayName("차단하면 서로가 만든 모임이 양쪽 모두에게서 사라지고 신청도 할 수 없다")
    void block_hidesMeetupsFromBothSides() throws Exception {
        LocalInterviewMeetup hosts = saveMeetup("방장의 모임");
        LocalInterviewMeetup applicants = saveMeetup(
                applicantUser, "신청자의 모임", LATITUDE, LONGITUDE, hosts.getStartsAt().plusSeconds(60), 4);
        search(applicantToken).andExpect(jsonPath("$.data.meetups.length()").value(2));

        block(recordOf(hosts, hostUser), applicantToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andDo(document("user-block",
                        resource(UserBlockDocs.blockSuccess())
                ));

        search(applicantToken)
                .andExpect(jsonPath("$.data.meetups.length()").value(1))
                .andExpect(jsonPath("$.data.pagination.totalElements").value(1))
                .andExpect(jsonPath("$.data.meetups[0].title").value("신청자의 모임"));
        search(hostToken)
                .andExpect(jsonPath("$.data.meetups.length()").value(1))
                .andExpect(jsonPath("$.data.meetups[0].title").value("방장의 모임"));
        mockMvc.perform(get("/api/local-interview-meetups")
                        .header("Authorization", hostToken)
                        .param("swLat", "37.5").param("swLng", "126.9").param("neLat", "37.6").param("neLng", "127.0"))
                .andExpect(jsonPath("$.data.meetups.length()").value(1));
        for (ResultActions hidden : new ResultActions[]{
                detail(hosts, applicantToken), join(hosts, applicantToken),
                detail(applicants, hostToken), join(applicants, hostToken)}) {
            hidden.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"))
                    .andExpect(jsonPath("$.message").value("모임을 찾을 수 없습니다."));
        }
        search(thirdToken).andExpect(jsonPath("$.data.meetups.length()").value(2));
    }

    @ParameterizedTest(name = "차단하기 전 상태: {0}")
    @ValueSource(strings = {"PENDING", "APPROVED"})
    @DisplayName("상대 모임에서 나는 취소로 빠지고, 내 모임에서 상대는 거절로 바뀌며, 확정된 자리는 다시 빈다")
    void block_separatesUpcomingMeetups(String before) throws Exception {
        LocalInterviewMeetup theirs = saveMeetup("상대 모임");
        LocalInterviewMeetup mine = saveMeetup(
                applicantUser, "내 모임", LATITUDE, LONGITUDE, theirs.getStartsAt(), 4);
        boolean approved = before.equals("APPROVED");
        LocalInterviewMeetupParticipant me = approved ? saveApproved(theirs, applicantUser) : savePending(theirs, applicantUser);
        LocalInterviewMeetupParticipant them = approved ? saveApproved(mine, hostUser) : savePending(mine, hostUser);
        assertThat(theirs.getCurrentParticipants()).isEqualTo(approved ? 2 : 1);

        block(recordOf(theirs, hostUser), applicantToken).andExpect(status().isOk());

        assertThat(me.getStatus()).isEqualTo(MeetupParticipationStatus.CANCELLED);
        assertThat(them.getStatus()).isEqualTo(MeetupParticipationStatus.REJECTED);
        assertThat(theirs.getCurrentParticipants()).isEqualTo(1);
        assertThat(mine.getCurrentParticipants()).isEqualTo(1);
    }

    @Test
    @DisplayName("방장이 차단한 신청자는 거절된 신청자와 완전히 같은 응답을 받는다. 다르면 차단당한 것이 드러난다")
    void block_looksTheSameAsRejection() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetupParticipant rejected = savePending(meetup, applicantUser);
        LocalInterviewMeetupParticipant blocked = savePending(meetup, thirdUser);

        review(meetup, rejected.getId(), "REJECTED").andExpect(status().isOk());
        block(blocked, hostToken).andExpect(status().isOk());

        detail(meetup, applicantToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.myParticipationStatus").value("REJECTED"));
        search(applicantToken).andExpect(jsonPath("$.data.meetups.length()").value(1));
        assertThat(answerOf(detail(meetup, thirdToken))).isEqualTo(answerOf(detail(meetup, applicantToken)));
        assertThat(answerOf(search(thirdToken))).isEqualTo(answerOf(search(applicantToken)));
        assertThat(answerOf(myMeetups(thirdToken))).isEqualTo(answerOf(myMeetups(applicantToken)));
        assertThat(answerOf(join(meetup, thirdToken))).isEqualTo(answerOf(join(meetup, applicantToken)));
        assertThat(answerOf(leave(meetup, thirdToken))).isEqualTo(answerOf(leave(meetup, applicantToken)));
    }

    @ParameterizedTest(name = "차단당하기 전 상태: {0}")
    @ValueSource(strings = {"PENDING", "APPROVED", "CANCELLED"})
    @DisplayName("방장이 먼저 차단해도 신청하거나 참여했던 사람은 모임과 방장을 신고하고 차단할 수 있다. 다시 신청할 수는 없다")
    void blockedByHost_canStillReportAndBlock(String before) throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetupParticipant host = recordOf(meetup, hostUser);
        LocalInterviewMeetupParticipant me = before.equals("APPROVED")
                ? saveApproved(meetup, applicantUser)
                : savePending(meetup, applicantUser);
        if (before.equals("CANCELLED")) {
            leave(meetup, applicantToken).andExpect(status().isOk());
        }

        block(me, hostToken).andExpect(status().isOk());

        report(meetup, applicantToken, null, "SCAM", null).andExpect(status().isOk());
        report(meetup, applicantToken, host.getId(), "SCAM", null).andExpect(status().isOk());
        join(meetup, applicantToken)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("거절된 모임에는 다시 신청할 수 없습니다."));
        block(host, applicantToken).andExpect(status().isOk());
        assertThat(blockRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("방장이 모임을 취소하고 차단해도, 내가 방장을 먼저 차단해도 신고할 수 있다")
    void report_afterCancelOrMyBlock() throws Exception {
        LocalInterviewMeetup cancelled = saveMeetup("취소된 모임");
        LocalInterviewMeetupParticipant me = saveApproved(cancelled, applicantUser);
        cancel(cancelled, hostToken).andExpect(status().isOk());
        block(me, hostToken).andExpect(status().isOk());
        LocalInterviewMeetup blockedByMe = saveMeetup("내가 차단한 방장의 모임");
        saveApproved(blockedByMe, thirdUser);
        block(recordOf(blockedByMe, hostUser), thirdToken).andExpect(status().isOk());

        detail(cancelled, applicantToken).andExpect(jsonPath("$.data.isCancelled").value(true));
        report(cancelled, applicantToken, null, "SCAM", null).andExpect(status().isOk());
        search(thirdToken).andExpect(jsonPath("$.data.meetups.length()").value(0));
        report(blockedByMe, thirdToken, recordOf(blockedByMe, hostUser).getId(), "SAFETY", null)
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("내 모임: 내가 차단한 방장의 모임은 빠지고, 나를 차단한 방장의 모임은 거절된 모임으로 남는다")
    void block_myMeetups() throws Exception {
        LocalInterviewMeetup theirs = saveMeetup("상대 모임");
        saveApproved(theirs, applicantUser);
        LocalInterviewMeetup mine = saveMeetup(
                applicantUser, "내 모임", LATITUDE, LONGITUDE, theirs.getStartsAt().plusSeconds(60), 4);
        saveApproved(mine, hostUser);

        block(recordOf(theirs, hostUser), applicantToken).andExpect(status().isOk());

        myMeetups(applicantToken)
                .andExpect(jsonPath("$.data.meetups.length()").value(1))
                .andExpect(jsonPath("$.data.meetups[0].title").value("내 모임"));
        myMeetups(hostToken)
                .andExpect(jsonPath("$.data.meetups.length()").value(2))
                .andExpect(jsonPath("$.data.meetups[1].title").value("내 모임"))
                .andExpect(jsonPath("$.data.meetups[1].myParticipationStatus").value("REJECTED"))
                .andExpect(jsonPath("$.data.meetups[1].placeName").value(nullValue()));
    }

    @Test
    @DisplayName("다른 사람이 연 모임에 함께 있으면 둘 다 그대로 남는다")
    void block_keepsThirdPartyMeetup() throws Exception {
        LocalInterviewMeetup thirds = saveMeetup(
                thirdUser, "제삼자의 모임", LATITUDE, LONGITUDE, Instant.now().plus(2, ChronoUnit.DAYS), 4);
        LocalInterviewMeetupParticipant me = saveApproved(thirds, applicantUser);
        LocalInterviewMeetupParticipant them = saveApproved(thirds, hostUser);

        block(them, applicantToken).andExpect(status().isOk());

        assertThat(me.getStatus()).isEqualTo(MeetupParticipationStatus.APPROVED);
        assertThat(them.getStatus()).isEqualTo(MeetupParticipationStatus.APPROVED);
        assertThat(thirds.getCurrentParticipants()).isEqualTo(3);
        detail(thirds, applicantToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.participantSummaries.length()").value(3));
    }

    @Test
    @DisplayName("함께한 지난 모임은 차단한 뒤에도 양쪽에 그대로 보이고 신고할 수 있다")
    void block_keepsSharedPastMeetup() throws Exception {
        LocalInterviewMeetup past = saveMeetup(
                hostUser, "지난 모임", LATITUDE, LONGITUDE, Instant.now().minus(1, ChronoUnit.DAYS), 4);
        LocalInterviewMeetupParticipant attended = saveApproved(past, applicantUser);
        LocalInterviewMeetupParticipant host = recordOf(past, hostUser);

        block(host, applicantToken).andExpect(status().isOk());

        assertThat(attended.getStatus()).isEqualTo(MeetupParticipationStatus.APPROVED);
        detail(past, applicantToken).andExpect(status().isOk());
        myMeetups(applicantToken).andExpect(jsonPath("$.data.meetups.length()").value(1));
        myMeetups(hostToken).andExpect(jsonPath("$.data.meetups[0].currentParticipants").value(2));
        report(past, applicantToken, host.getId(), "HARASSMENT", null).andExpect(status().isOk());
    }

    @Test
    @DisplayName("같은 사람을 두 번 차단해도 성공하고 기록은 하나다")
    void block_twice() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetupParticipant host = recordOf(meetup, hostUser);

        block(host, applicantToken).andExpect(status().isOk());
        block(host, applicantToken).andExpect(status().isOk());

        assertThat(blockRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("목록: 내가 차단한 사람을 최근 순으로 보내고, 이름을 볼 수 없던 때 차단했으면 nickname이 null이다")
    void getBlocks() throws Exception {
        LocalInterviewMeetup first = saveMeetup("신청하지 않은 모임");
        LocalInterviewMeetup second = saveMeetup(
                thirdUser, "확정된 모임", LATITUDE, LONGITUDE, first.getStartsAt(), 4);
        saveApproved(second, applicantUser);
        block(recordOf(first, hostUser), applicantToken).andExpect(status().isOk());
        block(recordOf(second, thirdUser), applicantToken).andExpect(status().isOk());

        getBlocks(applicantToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.blocks.length()").value(2))
                .andExpect(jsonPath("$.data.blocks[0].meetupTitle").value("확정된 모임"))
                .andExpect(jsonPath("$.data.blocks[0].nickname").value("세번째지원자"))
                .andExpect(jsonPath("$.data.blocks[0].blockId").isNotEmpty())
                .andExpect(jsonPath("$.data.blocks[0].blockedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.blocks[0].userId").doesNotExist())
                .andExpect(jsonPath("$.data.blocks[1].meetupTitle").value("신청하지 않은 모임"))
                .andExpect(jsonPath("$.data.blocks[1].nickname").value(nullValue()))
                .andDo(document("user-blocks",
                        resource(UserBlockDocs.getBlocksSuccess())
                ));
        getBlocks(hostToken).andExpect(jsonPath("$.data.blocks.length()").value(0));
    }

    @Test
    @DisplayName("차단을 풀면 모임이 다시 보이지만 취소된 참여는 돌아오지 않는다. 다시 신청할 수는 있다")
    void unblock_success() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetupParticipant me = saveApproved(meetup, applicantUser);
        block(recordOf(meetup, hostUser), applicantToken).andExpect(status().isOk());
        UUID blockId = blockRepository.findAll().getFirst().getId();
        join(meetup, applicantToken).andExpect(status().isBadRequest());

        unblock(blockId, applicantToken)
                .andExpect(status().isOk())
                .andDo(document("user-unblock",
                        resource(UserBlockDocs.unblockSuccess())
                ));

        detail(meetup, applicantToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.myParticipationStatus").value("CANCELLED"));
        search(applicantToken).andExpect(jsonPath("$.data.meetups.length()").value(1));
        assertThat(me.getStatus()).isEqualTo(MeetupParticipationStatus.CANCELLED);
        join(meetup, applicantToken).andExpect(status().isOk());
    }

    @Test
    @DisplayName("다른 사람의 차단은 풀 수 없다 (404)")
    void unblock_othersBlock_returnsNotFound() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        block(recordOf(meetup, hostUser), applicantToken).andExpect(status().isOk());

        unblock(blockRepository.findAll().getFirst().getId(), hostToken)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"))
                .andDo(document("user-unblock-not-found",
                        resource(UserBlockDocs.unblockNotFound())
                ));
        assertThat(blockRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("가리킬 수 없는 사람과 없는 사람은 404, 나 자신과 형식이 틀린 participantId는 400")
    void block_invalidTarget() throws Exception {
        LocalInterviewMeetup meetup = saveMeetup("연남동 모의면접");
        LocalInterviewMeetupParticipant pending = savePending(meetup, applicantUser);

        block(pending, thirdToken)
                .andExpect(status().isNotFound())
                .andDo(document("user-block-not-found",
                        resource(UserBlockDocs.blockNotFound())
                ));
        blockWith("\"" + UUID.randomUUID() + "\"", thirdToken).andExpect(status().isNotFound());
        for (ResultActions invalid : new ResultActions[]{
                block(pending, applicantToken),
                blockWith("null", thirdToken),
                blockWith("\"not-a-uuid\"", thirdToken)}) {
            invalid.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("VALIDATION_ERROR"));
        }
        assertThat(blockRepository.count()).isZero();
    }

    @Test
    @DisplayName("탈퇴하면 그 사람이 했거나 당한 차단이 모두 지워진다")
    void withdrawal_deletesBlocks() throws Exception {
        LocalInterviewMeetup hosts = saveMeetup("방장의 모임");
        LocalInterviewMeetup applicants = saveMeetup(
                applicantUser, "신청자의 모임", LATITUDE, LONGITUDE, hosts.getStartsAt(), 4);
        block(recordOf(hosts, hostUser), applicantToken).andExpect(status().isOk());
        block(recordOf(applicants, applicantUser), thirdToken).andExpect(status().isOk());
        block(recordOf(hosts, hostUser), thirdToken).andExpect(status().isOk());

        withdraw(applicantUser, applicantToken).andExpect(status().isOk());

        assertThat(blockRepository.count()).isEqualTo(1);
        getBlocks(thirdToken).andExpect(jsonPath("$.data.blocks[0].meetupTitle").value("방장의 모임"));
    }

    /** 답한 시각만 뺀 응답 전체 */
    private String answerOf(ResultActions result) throws Exception {
        MockHttpServletResponse response = result.andReturn().getResponse();
        ObjectNode body = (ObjectNode) objectMapper.readTree(response.getContentAsString());
        body.remove("timestamp");
        return response.getStatus() + " " + body;
    }

    private ResultActions block(LocalInterviewMeetupParticipant target, String token) throws Exception {
        return blockWith("\"" + target.getId() + "\"", token);
    }

    private ResultActions blockWith(String participantIdJson, String token) throws Exception {
        return mockMvc.perform(post("/api/users/me/blocks")
                .header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"participantId\": " + participantIdJson + "}"));
    }

    private ResultActions getBlocks(String token) throws Exception {
        return mockMvc.perform(get("/api/users/me/blocks").header("Authorization", token));
    }

    private ResultActions unblock(UUID blockId, String token) throws Exception {
        return mockMvc.perform(delete("/api/users/me/blocks/{blockId}", blockId).header("Authorization", token));
    }
}
