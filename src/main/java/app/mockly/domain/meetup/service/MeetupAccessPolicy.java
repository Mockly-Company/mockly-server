package app.mockly.domain.meetup.service;

import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.entity.MeetupParticipationStatus;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static app.mockly.domain.meetup.service.MeetupRelation.APPROVED;
import static app.mockly.domain.meetup.service.MeetupRelation.HOST;
import static app.mockly.domain.meetup.service.MeetupRelation.NONE;
import static app.mockly.domain.meetup.service.MeetupRelation.PENDING;

/**
 * 모임에서 누가 무엇을 보고 할 수 있는지 정하는 유일한 곳. 모든 모임 API와 응답이 이 결과를 쓴다.
 * 방장은 모임마다 다르므로 계정 역할이 아니라 모임과의 관계로 나눈다.
 */
@Component
public class MeetupAccessPolicy {

    private static final Map<MeetupPermission, Set<MeetupRelation>> GRANTS = Map.of(
            MeetupPermission.VIEW_EXACT_PLACE, EnumSet.of(APPROVED, HOST),
            MeetupPermission.VIEW_NICKNAMES, EnumSet.of(APPROVED, HOST),
            MeetupPermission.APPLY, EnumSet.of(NONE),
            MeetupPermission.LEAVE, EnumSet.of(PENDING, APPROVED),
            MeetupPermission.REVIEW_APPLICANTS, EnumSet.of(HOST),
            MeetupPermission.CANCEL_MEETUP, EnumSet.of(HOST),
            MeetupPermission.REPORT_MEETUP, EnumSet.of(NONE, PENDING, APPROVED)
    );

    /** @param myRecord 보는 사람의 참여 기록. 없으면 null */
    public MeetupRelation relationOf(LocalInterviewMeetup meetup, UUID viewerId, LocalInterviewMeetupParticipant myRecord) {
        if (meetup.isHost(viewerId)) {
            return HOST;
        }
        if (myRecord == null) {
            return NONE;
        }
        return switch (myRecord.getStatus()) {
            case APPROVED -> APPROVED;
            case PENDING -> PENDING;
            case REJECTED, CANCELLED -> NONE;
        };
    }

    public boolean isGranted(MeetupRelation relation, MeetupPermission permission) {
        return GRANTS.get(permission).contains(relation);
    }

    /** 차단한 사이면 숨길 모임인지. 함께한 지난 모임은 나중에라도 신고할 수 있게 남긴다. */
    public boolean isHiddenByBlock(LocalInterviewMeetup meetup, MeetupRelation relation, Instant now) {
        boolean attended = relation == APPROVED && meetup.hasStarted(now) && !meetup.isCancelled();
        return relation != HOST && !attended;
    }

    /** 신고하거나 차단할 수 있는 사람인지. 나 자신인지는 따로 확인한다. */
    public boolean canTarget(MeetupRelation relation, LocalInterviewMeetupParticipant target) {
        return switch (relation) {
            case HOST -> true;
            case APPROVED -> target.getStatus() == MeetupParticipationStatus.APPROVED;
            case PENDING, NONE -> target.isHost();
        };
    }
}
