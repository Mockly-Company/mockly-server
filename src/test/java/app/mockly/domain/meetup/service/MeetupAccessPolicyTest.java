package app.mockly.domain.meetup.service;

import app.mockly.domain.auth.entity.User;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant.ProfileSnapshot;
import app.mockly.domain.meetup.entity.MeetupJobCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MeetupAccessPolicyTest {

    private static final Instant NOW = Instant.parse("2026-12-27T10:00:00Z");

    private final MeetupAccessPolicy policy = new MeetupAccessPolicy();
    private final User host = user();
    private final User member = user();
    private final LocalInterviewMeetup meetup = LocalInterviewMeetup.builder().id(UUID.randomUUID()).host(host).build();

    @ParameterizedTest(name = "{0} | 관계 없음 {1} | 신청 중 {2} | 확정 {3} | 방장 {4}")
    @CsvSource(delimiter = '|', textBlock = """
            VIEW_EXACT_PLACE  | X | X | O | O
            VIEW_NICKNAMES    | X | X | O | O
            APPLY             | O | X | X | X
            LEAVE             | X | O | O | X
            REVIEW_APPLICANTS | X | X | X | O
            CANCEL_MEETUP     | X | X | X | O
            REPORT_MEETUP     | O | O | O | X
            """)
    @DisplayName("관계마다 할 수 있는 것이 기획 8.7의 표와 같다")
    void permissions(MeetupPermission permission, char none, char pending, char approved, char hosting) {
        assertThat(mark(MeetupRelation.NONE, permission)).isEqualTo(none);
        assertThat(mark(MeetupRelation.PENDING, permission)).isEqualTo(pending);
        assertThat(mark(MeetupRelation.APPROVED, permission)).isEqualTo(approved);
        assertThat(mark(MeetupRelation.HOST, permission)).isEqualTo(hosting);
    }

    @ParameterizedTest(name = "{0} | 방장 {1} | 확정 {2} | 신청 중 {3} | 거절 {4} | 취소 {5}")
    @CsvSource(delimiter = '|', textBlock = """
            NONE     | O | X | X | X | X
            PENDING  | O | X | X | X | X
            APPROVED | O | O | X | X | X
            HOST     | O | O | O | O | O
            """)
    @DisplayName("신고·차단할 수 있는 사람: 확정 전에는 방장만, 확정되면 참여자 모두, 방장은 신청자까지")
    void targets(MeetupRelation relation, char hosting, char approved, char pending, char rejected, char cancelled) {
        assertThat(mark(relation, hostRecord())).isEqualTo(hosting);
        assertThat(mark(relation, approvedRecord())).isEqualTo(approved);
        assertThat(mark(relation, pendingRecord())).isEqualTo(pending);
        assertThat(mark(relation, rejectedRecord())).isEqualTo(rejected);
        assertThat(mark(relation, cancelledRecord())).isEqualTo(cancelled);
    }

    @Test
    @DisplayName("관계는 모임의 방장과 내 참여 기록으로 정하고, 거절·취소된 사람은 관계 없음이다")
    void relation() {
        assertThat(policy.relationOf(meetup, host.getId(), hostRecord())).isEqualTo(MeetupRelation.HOST);
        assertThat(policy.relationOf(meetup, member.getId(), approvedRecord())).isEqualTo(MeetupRelation.APPROVED);
        assertThat(policy.relationOf(meetup, member.getId(), pendingRecord())).isEqualTo(MeetupRelation.PENDING);
        assertThat(policy.relationOf(meetup, member.getId(), rejectedRecord())).isEqualTo(MeetupRelation.NONE);
        assertThat(policy.relationOf(meetup, member.getId(), cancelledRecord())).isEqualTo(MeetupRelation.NONE);
        assertThat(policy.relationOf(meetup, member.getId(), null)).isEqualTo(MeetupRelation.NONE);
    }

    @ParameterizedTest(name = "{0} | 예정 {1} | 시작함 {2} | 취소됨 {3}")
    @CsvSource(delimiter = '|', textBlock = """
            NONE     | X | X | X
            PENDING  | X | X | X
            APPROVED | X | O | X
            HOST     | O | O | O
            """)
    @DisplayName("내가 차단한 방장의 모임 가운데 내 모임에 남는 것은 확정된 채 시작한 모임, 곧 함께한 지난 모임뿐이다")
    void visibilityAfterMyBlock(MeetupRelation relation, char upcoming, char started, char cancelled) {
        assertThat(visibility(relation, meetupAt(NOW.plusSeconds(1), null))).isEqualTo(upcoming);
        assertThat(visibility(relation, meetupAt(NOW, null))).isEqualTo(started);
        assertThat(visibility(relation, meetupAt(NOW, NOW.minusSeconds(60)))).isEqualTo(cancelled);
    }

    private char visibility(MeetupRelation relation, LocalInterviewMeetup meetup) {
        return policy.isHiddenByBlock(meetup, relation, NOW) ? 'X' : 'O';
    }

    private LocalInterviewMeetup meetupAt(Instant startsAt, Instant cancelledAt) {
        return LocalInterviewMeetup.builder().host(host).startsAt(startsAt).cancelledAt(cancelledAt).build();
    }

    private char mark(MeetupRelation relation, MeetupPermission permission) {
        return policy.isGranted(relation, permission) ? 'O' : 'X';
    }

    private char mark(MeetupRelation relation, LocalInterviewMeetupParticipant target) {
        return policy.canTarget(relation, target) ? 'O' : 'X';
    }

    private LocalInterviewMeetupParticipant hostRecord() {
        return LocalInterviewMeetupParticipant.createHost(meetup, host, profile(), NOW);
    }

    private LocalInterviewMeetupParticipant pendingRecord() {
        return LocalInterviewMeetupParticipant.createApplicant(meetup, member, null, profile(), NOW);
    }

    private LocalInterviewMeetupParticipant approvedRecord() {
        LocalInterviewMeetupParticipant participant = pendingRecord();
        participant.approve(NOW);
        return participant;
    }

    private LocalInterviewMeetupParticipant rejectedRecord() {
        LocalInterviewMeetupParticipant participant = pendingRecord();
        participant.reject(NOW);
        return participant;
    }

    private LocalInterviewMeetupParticipant cancelledRecord() {
        LocalInterviewMeetupParticipant participant = approvedRecord();
        participant.cancel(NOW);
        return participant;
    }

    private static ProfileSnapshot profile() {
        return new ProfileSnapshot(MeetupJobCategory.DESIGNER, null, 1);
    }

    private static User user() {
        return User.builder().id(UUID.randomUUID()).name("닉네임").build();
    }
}
