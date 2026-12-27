package app.mockly.domain.meetup.service;

import app.mockly.domain.auth.entity.User;
import app.mockly.domain.meetup.dto.request.CreateMeetupParticipantRequest;
import app.mockly.domain.meetup.dto.request.UpdateMeetupParticipantStatusRequest;
import app.mockly.domain.meetup.dto.response.GetMeetupApplicantsResponse;
import app.mockly.domain.meetup.entity.LocalInterviewMeetup;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant;
import app.mockly.domain.meetup.entity.LocalInterviewMeetupParticipant.ProfileSnapshot;
import app.mockly.domain.meetup.entity.MeetupParticipationStatus;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupParticipantRepository;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupRepository;
import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 참여 신청, 취소, 심사. 인원이 바뀌는 일은 모두 모임 행을 잠그고 한다.
 * 여러 행을 잠글 때는 교착을 피하려고 언제나 사용자(id 순), 모임(id 순) 순서로 잠근다.
 */
@Service
@RequiredArgsConstructor
public class MeetupParticipationService {

    private final MeetupAccessService accessService;
    private final MeetupAccessPolicy accessPolicy;
    private final LocalInterviewMeetupRepository meetupRepository;
    private final LocalInterviewMeetupParticipantRepository participantRepository;

    @Transactional
    public void joinMeetup(UUID userId, UUID meetupId, CreateMeetupParticipantRequest request) {
        User applicant = accessService.lockMember(userId);
        MeetupAccess access = accessService.openForUpdate(userId, meetupId);
        LocalInterviewMeetup meetup = access.meetup();
        LocalInterviewMeetupParticipant myRecord = access.myRecord();

        if (!accessPolicy.isGranted(access.relation(), MeetupPermission.APPLY)) {
            throw access.relation() == MeetupRelation.HOST
                    ? new BusinessException(ApiStatusCode.VALIDATION_ERROR, "본인이 개설한 모임에는 참여 신청할 수 없습니다.")
                    : new BusinessException(ApiStatusCode.DUPLICATE_RESOURCE, "이미 참여 신청했거나 참여 중인 모임입니다.");
        }
        // 차단한 사이라고 답하면 차단당한 것이 드러나므로 거절된 사람과 똑같이 답한다.
        if (myRecord != null && (myRecord.getStatus() == MeetupParticipationStatus.REJECTED
                || accessService.isBlockedWithHost(access))) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "거절된 모임에는 다시 신청할 수 없습니다.");
        }
        Instant now = Instant.now();
        requireChangeable(meetup, now);
        if (meetup.isRecruitmentClosed(now)) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "모집이 마감된 모임입니다.");
        }
        if (meetup.isFull()) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "정원이 마감된 모임입니다.");
        }

        ProfileSnapshot profile = ProfileSnapshot.from(applicant)
                .orElseThrow(() -> new BusinessException(ApiStatusCode.PROFILE_REQUIRED));
        String message = request != null && request.message() != null && !request.message().isBlank()
                ? request.message().trim()
                : null;
        if (myRecord != null) {
            myRecord.reapply(message, profile, now);
            return;
        }
        participantRepository.save(
                LocalInterviewMeetupParticipant.createApplicant(meetup, applicant, message, profile, now)
        );
    }

    @Transactional
    public void leaveMeetup(UUID userId, UUID meetupId) {
        MeetupAccess access = accessService.openForUpdate(userId, meetupId);

        if (!accessPolicy.isGranted(access.relation(), MeetupPermission.LEAVE)) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, access.relation() == MeetupRelation.HOST
                    ? "방장은 본인 모임에서 탈퇴할 수 없습니다."
                    : "취소 가능한 참여 신청 내역이 없습니다.");
        }

        Instant now = Instant.now();
        requireChangeable(access.meetup(), now);
        access.myRecord().cancel(now);
    }

    /** 아직 시작하지 않은 모임에서 이 사람을 모두 뺀다. 연 모임은 취소하고, 지난 모임의 기록은 남긴다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void leaveUpcomingMeetups(UUID userId, Instant now) {
        List<LocalInterviewMeetup> upcoming = meetupRepository.findUpcomingByMemberForUpdate(userId, now);

        for (LocalInterviewMeetupParticipant record
                : participantRepository.findAllByMeetupInAndUserIdIn(upcoming, List.of(userId))) {
            if (record.isHost()) {
                record.getMeetup().cancel(now);
            } else if (record.getStatus().isActive()) {
                record.cancel(now);
            }
        }
    }

    @Transactional(readOnly = true)
    public GetMeetupApplicantsResponse getMeetupApplicants(UUID userId, UUID meetupId) {
        MeetupAccess access = accessService.open(userId, meetupId);
        requireReviewer(access, "방장만 신청자 목록을 조회할 수 있습니다.");

        return new GetMeetupApplicantsResponse(participantRepository.findAllByMeetupIdWithUser(meetupId).stream()
                .map(GetMeetupApplicantsResponse.MeetupApplicantItem::from)
                .toList());
    }

    @Transactional
    public void reviewApplicant(
            UUID userId,
            UUID meetupId,
            UUID participantId,
            UpdateMeetupParticipantStatusRequest request
    ) {
        if (request.status() != MeetupParticipationStatus.APPROVED
                && request.status() != MeetupParticipationStatus.REJECTED) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "심사 결과는 APPROVED 또는 REJECTED만 허용됩니다.");
        }

        MeetupAccess access = accessService.openForUpdate(userId, meetupId);
        requireReviewer(access, "방장만 참여 신청을 승인하거나 거절할 수 있습니다.");

        LocalInterviewMeetup meetup = access.meetup();
        LocalInterviewMeetupParticipant applicant = participantRepository.findByIdAndMeetupId(participantId, meetupId)
                .orElseThrow(() -> new BusinessException(ApiStatusCode.RESOURCE_NOT_FOUND, "참여 신청 내역을 찾을 수 없습니다."));
        if (applicant.getStatus() != MeetupParticipationStatus.PENDING) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "승인 대기(PENDING) 상태의 신청자만 처리할 수 있습니다.");
        }

        Instant now = Instant.now();
        requireChangeable(meetup, now);
        if (request.status() == MeetupParticipationStatus.REJECTED) {
            applicant.reject(now);
            return;
        }
        if (meetup.isFull()) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "모임 정원이 가득 차 더 이상 승인할 수 없습니다.");
        }
        applicant.approve(now);
    }

    /**
     * 차단한 두 사람을 서로의 모임에서 갈라놓는다. 차단한 사람은 취소로 빠지고, 차단당한 사람은 거절된다.
     *
     * @param meetups {@link LocalInterviewMeetupRepository#findUpcomingBetweenForUpdate}로 잠근 모임
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void separate(List<LocalInterviewMeetup> meetups, UUID blockerId, UUID blockedId, Instant now) {
        for (LocalInterviewMeetupParticipant record
                : participantRepository.findAllByMeetupInAndUserIdIn(meetups, List.of(blockerId, blockedId))) {
            if (record.isHost() || !record.getStatus().isActive()) {
                continue;
            }
            if (record.getUser().getId().equals(blockerId)) {
                record.cancel(now);
            } else {
                record.reject(now);
            }
        }
    }

    private void requireChangeable(LocalInterviewMeetup meetup, Instant now) {
        if (meetup.isCalledOff()) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "취소된 모임입니다.");
        }
        if (meetup.hasStarted(now)) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "이미 시작한 모임입니다.");
        }
    }

    private void requireReviewer(MeetupAccess access, String message) {
        if (!accessPolicy.isGranted(access.relation(), MeetupPermission.REVIEW_APPLICANTS)) {
            throw new BusinessException(ApiStatusCode.FORBIDDEN, message);
        }
    }
}
