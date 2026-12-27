package app.mockly.domain.meetup.service;

import app.mockly.domain.auth.entity.User;
import app.mockly.domain.auth.repository.UserRepository;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupParticipantRepository;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupRepository;
import app.mockly.domain.meetup.repository.UserBlockRepository;
import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** 모임을 찾아 보는 사람과의 관계를 구한다. 볼 수 없는 모임은 없는 모임과 똑같이 404로 답한다. */
@Service
@RequiredArgsConstructor
public class MeetupAccessService {

    private final UserRepository userRepository;
    private final LocalInterviewMeetupRepository meetupRepository;
    private final LocalInterviewMeetupParticipantRepository participantRepository;
    private final UserBlockRepository blockRepository;
    private final MeetupAccessPolicy accessPolicy;

    /** 모임을 만들거나 신청할 사람을 잠그고 읽는다. 그사이 탈퇴하거나 정지된 사람은 여기서 막힌다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public User lockMember(UUID userId) {
        User user = userRepository.findByIdForUpdate(userId)
                .filter(existing -> !existing.isDeleted())
                .orElseThrow(() -> new BusinessException(ApiStatusCode.USER_NOT_FOUND));
        if (user.isLocalInterviewSuspended()) {
            throw new BusinessException(ApiStatusCode.LOCAL_INTERVIEW_SUSPENDED);
        }
        return user;
    }

    @Transactional(readOnly = true)
    public MeetupAccess open(UUID viewerId, UUID meetupId) {
        return resolve(viewerId, meetupRepository.findByIdWithHost(meetupId));
    }

    /** 모임 행을 잠그고 연다. 인원이나 참여 상태를 바꾸는 트랜잭션 안에서만 부른다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public MeetupAccess openForUpdate(UUID viewerId, UUID meetupId) {
        return resolve(viewerId, meetupRepository.findByIdForUpdate(meetupId));
    }

    private MeetupAccess resolve(UUID viewerId, Optional<LocalInterviewMeetup> found) {
        LocalInterviewMeetup meetup = found
                .filter(existing -> !existing.isHidden())
                .orElseThrow(this::meetupNotFound);
        LocalInterviewMeetupParticipant myRecord = participantRepository
                .findByMeetupIdAndUserId(meetup.getId(), viewerId)
                .orElse(null);
        MeetupRelation relation = accessPolicy.relationOf(meetup, viewerId, myRecord);

        if (accessPolicy.isHiddenByBlock(meetup, relation, Instant.now())
                && blockRepository.existsBetween(viewerId, meetup.getHost().getId())) {
            throw meetupNotFound();
        }
        return new MeetupAccess(meetup, viewerId, relation, myRecord);
    }

    /** 신고하거나 차단할 사람을 찾는다. 그럴 수 없는 사람은 없는 사람과 똑같이 404로 답한다. */
    @Transactional(readOnly = true)
    public LocalInterviewMeetupParticipant findTarget(MeetupAccess access, UUID participantId) {
        LocalInterviewMeetupParticipant target = participantRepository
                .findByIdAndMeetupId(participantId, access.meetup().getId())
                .orElseThrow(this::participantNotFound);
        if (target.getUser().getId().equals(access.viewerId())) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "나 자신은 신고하거나 차단할 수 없습니다.");
        }
        if (!accessPolicy.canTarget(access.relation(), target)) {
            throw participantNotFound();
        }
        return target;
    }

    private BusinessException meetupNotFound() {
        return new BusinessException(ApiStatusCode.RESOURCE_NOT_FOUND, "모임을 찾을 수 없습니다.");
    }

    private BusinessException participantNotFound() {
        return new BusinessException(ApiStatusCode.RESOURCE_NOT_FOUND, "참여자를 찾을 수 없습니다.");
    }
}
