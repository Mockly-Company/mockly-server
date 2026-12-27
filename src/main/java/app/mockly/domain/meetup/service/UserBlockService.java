package app.mockly.domain.meetup.service;

import app.mockly.domain.auth.entity.User;
import app.mockly.domain.auth.repository.UserRepository;
import app.mockly.domain.meetup.dto.request.CreateUserBlockRequest;
import app.mockly.domain.meetup.dto.response.GetUserBlocksResponse;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.UserBlock;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupParticipantRepository;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupParticipantRepository.ParticipantReference;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupRepository;
import app.mockly.domain.meetup.repository.UserBlockRepository;
import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserBlockService {

    private final UserBlockRepository blockRepository;
    private final UserRepository userRepository;
    private final LocalInterviewMeetupRepository meetupRepository;
    private final LocalInterviewMeetupParticipantRepository participantRepository;
    private final MeetupAccessService accessService;
    private final MeetupAccessPolicy accessPolicy;
    private final MeetupParticipationService participationService;

    /**
     * 두 사람과 서로의 예정된 모임을 모두 잠근 뒤에 상태를 읽는다.
     * 먼저 읽으면 그사이 끝난 신청이나 승인을 놓쳐, 차단한 사이의 참여가 남거나 인원이 어긋난다.
     */
    @Transactional
    public void block(UUID userId, CreateUserBlockRequest request) {
        ParticipantReference reference = participantRepository.findReferenceById(request.participantId())
                .orElseThrow(() -> new BusinessException(ApiStatusCode.RESOURCE_NOT_FOUND, "참여자를 찾을 수 없습니다."));
        UUID targetUserId = reference.getUserId();

        User blocker = userRepository.findAllByIdForUpdate(List.of(userId, targetUserId)).stream()
                .filter(user -> user.getId().equals(userId) && !user.isDeleted())
                .findFirst()
                .orElseThrow(() -> new BusinessException(ApiStatusCode.USER_NOT_FOUND));
        if (blockRepository.existsByBlockerIdAndBlockedId(userId, targetUserId)) {
            return;
        }
        Instant now = Instant.now();
        List<LocalInterviewMeetup> upcoming = meetupRepository.findUpcomingBetweenForUpdate(userId, targetUserId, now);

        MeetupAccess access = accessService.open(userId, reference.getMeetupId());
        User target = accessService.findTarget(access, request.participantId()).getUser();
        boolean canViewNickname = accessPolicy.isGranted(access.relation(), MeetupPermission.VIEW_NICKNAMES);

        blockRepository.save(UserBlock.create(
                blocker, target, canViewNickname ? target.getName() : null, access.meetup().getTitle()));
        participationService.separate(upcoming, userId, targetUserId, now);
    }

    @Transactional(readOnly = true)
    public GetUserBlocksResponse getBlocks(UUID userId) {
        return new GetUserBlocksResponse(blockRepository.findAllByBlockerIdOrderByCreatedAtDescIdDesc(userId).stream()
                .map(GetUserBlocksResponse.UserBlockItem::from)
                .toList());
    }

    @Transactional
    public void unblock(UUID userId, UUID blockId) {
        if (blockRepository.deleteByIdAndBlockerId(blockId, userId) == 0) {
            throw new BusinessException(ApiStatusCode.RESOURCE_NOT_FOUND, "차단 기록을 찾을 수 없습니다.");
        }
    }
}
