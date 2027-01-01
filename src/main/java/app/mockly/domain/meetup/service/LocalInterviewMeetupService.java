package app.mockly.domain.meetup.service;

import app.mockly.domain.auth.entity.User;
import app.mockly.domain.meetup.dto.MeetupPlace;
import app.mockly.domain.meetup.dto.MeetupSearchCriteria;
import app.mockly.domain.meetup.dto.request.CreateLocalInterviewMeetupRequest;
import app.mockly.domain.meetup.dto.response.*;
import app.mockly.domain.meetup.entity.*;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupParticipantRepository;
import app.mockly.domain.meetup.repository.LocalInterviewMeetupRepository;
import app.mockly.domain.meetup.repository.LocationUsageRecordRepository;
import app.mockly.domain.meetup.repository.UserBlockRepository;
import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class LocalInterviewMeetupService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final LocalInterviewMeetupRepository meetupRepository;
    private final MeetupSearchPlan searchPlan;
    private final LocalInterviewMeetupParticipantRepository participantRepository;
    private final UserBlockRepository blockRepository;
    private final LocationUsageRecordRepository locationUsageRecordRepository;
    private final SpatialDistancePolicy spatialDistancePolicy;
    private final MeetupAccessService accessService;
    private final MeetupAccessPolicy accessPolicy;

    /** 내 위치로 찾으면 위치 이용 기록도 함께 저장한다. */
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public GetLocalInterviewMeetupsResponse searchMeetups(UUID userId, MeetupSearchCriteria criteria) {
        SpatialDistancePolicy.BoundingBox box = spatialDistancePolicy.resolveAndValidate(criteria);
        searchPlan.apply();
        if (box.radiusMode() && criteria.centerType() == MeetupSearchCenterType.DEVICE) {
            locationUsageRecordRepository.save(
                    LocationUsageRecord.create(userId, LocationUsagePurpose.MEETUP_SEARCH));
        }
        Instant now = Instant.now();
        int page = criteria.page();
        int size = criteria.size();
        Pageable pageable = PageRequest.of(page - 1, size);

        MeetupSortType effectiveSort = criteria.sort() != null
                ? criteria.sort()
                : (box.radiusMode() ? MeetupSortType.DISTANCE : MeetupSortType.STARTS_AT);

        Page<LocalInterviewMeetup> meetupPage;
        List<GetLocalInterviewMeetupsResponse.MeetupListItem> pageItems;

        if (box.radiusMode()) {
            meetupPage = effectiveSort == MeetupSortType.DISTANCE
                    ? meetupRepository.searchInRadiusOrderByDistance(
                            userId,
                            now,
                            box.minLat(),
                            box.maxLat(),
                            box.minLng(),
                            box.maxLng(),
                            box.originLat(),
                            box.originLng(),
                            box.cosOriginLat(),
                            box.maxHaversineH(),
                            criteria.jobCategory(),
                            criteria.jobRole(),
                            criteria.interviewType(),
                            criteria.experienceLevel(),
                            pageable
                    )
                    : meetupRepository.searchInRadiusOrderByStartsAt(
                            userId,
                            now,
                            box.minLat(),
                            box.maxLat(),
                            box.minLng(),
                            box.maxLng(),
                            box.originLat(),
                            box.originLng(),
                            box.cosOriginLat(),
                            box.maxHaversineH(),
                            criteria.jobCategory(),
                            criteria.jobRole(),
                            criteria.interviewType(),
                            criteria.experienceLevel(),
                            pageable
                    );

            pageItems = meetupPage.getContent().stream()
                    .map(meetup -> {
                        int distance = spatialDistancePolicy.calculateDistanceMeters(
                                box.originLat(),
                                box.originLng(),
                                meetup.getApproximateLatitude(),
                                meetup.getApproximateLongitude()
                        );
                        return GetLocalInterviewMeetupsResponse.MeetupListItem.from(meetup, distance);
                    })
                    .toList();
        } else {
            meetupPage = meetupRepository.searchInBounds(
                    userId,
                    now,
                    box.minLat(),
                    box.maxLat(),
                    box.minLng(),
                    box.maxLng(),
                    criteria.jobCategory(),
                    criteria.jobRole(),
                    criteria.interviewType(),
                    criteria.experienceLevel(),
                    pageable
            );

            pageItems = meetupPage.getContent().stream()
                    .map(meetup -> GetLocalInterviewMeetupsResponse.MeetupListItem.from(meetup, null))
                    .toList();
        }

        return new GetLocalInterviewMeetupsResponse(
                pageItems,
                new GetLocalInterviewMeetupsResponse.Pagination(
                        page,
                        size,
                        meetupPage.getTotalElements(),
                        meetupPage.getTotalPages(),
                        meetupPage.hasNext()
                )
        );
    }

    /** 내 위치를 받아 거리를 계산하면 위치 이용 기록도 함께 저장한다. */
    @Transactional
    public GetLocalInterviewMeetupDetailResponse getMeetupDetail(
            UUID userId,
            UUID meetupId,
            Double latitude,
            Double longitude
    ) {
        MeetupAccess access = accessService.open(userId, meetupId);
        LocalInterviewMeetup meetup = access.meetup();
        MeetupPlace place = placeFor(meetup, access.relation());
        boolean canViewNicknames = accessPolicy.isGranted(access.relation(), MeetupPermission.VIEW_NICKNAMES);

        List<GetLocalInterviewMeetupDetailResponse.ParticipantSummary> summaries = participantRepository
                .findAllByMeetupIdAndStatusWithUser(meetupId, MeetupParticipationStatus.APPROVED).stream()
                .map(participant -> {
                    boolean isMe = participant.getUser().getId().equals(userId);
                    return GetLocalInterviewMeetupDetailResponse.ParticipantSummary.of(
                            participant,
                            !isMe && accessPolicy.canTarget(access.relation(), participant),
                            canViewNicknames
                    );
                })
                .toList();

        Integer distanceMeters = null;
        if (latitude != null && longitude != null) {
            spatialDistancePolicy.validateCoordinate(latitude, longitude);
            distanceMeters = spatialDistancePolicy.calculateDistanceMeters(
                    latitude, longitude, meetup.getApproximateLatitude(), meetup.getApproximateLongitude());
            locationUsageRecordRepository.save(
                    LocationUsageRecord.create(userId, LocationUsagePurpose.MEETUP_DISTANCE));
        }

        return new GetLocalInterviewMeetupDetailResponse(
                meetup.getId().toString(),
                meetup.getTitle(),
                meetup.getDescription(),
                meetup.getJobCategory(),
                meetup.getJobRole(),
                meetup.getInterviewType(),
                meetup.getExperienceLevel(),
                meetup.getStartsAt(),
                meetup.getEndsAt(),
                meetup.getCurrentParticipants(),
                meetup.getMaxParticipants(),
                meetup.getAddressLabel(),
                place.placeName(),
                place.fullAddress(),
                distanceMeters,
                place.latitude(),
                place.longitude(),
                summaries,
                meetup.isFull(),
                meetup.getCreatedAt(),
                meetup.getRecruitDeadline(),
                access.myRecord() != null ? access.myRecord().getStatus() : null,
                access.relation() == MeetupRelation.HOST,
                meetup.isCalledOff()
        );
    }

    @Transactional
    public CreateLocalInterviewMeetupResponse createMeetup(UUID userId, CreateLocalInterviewMeetupRequest request) {
        User hostUser = accessService.lockMember(userId);
        LocalInterviewMeetupParticipant.ProfileSnapshot hostProfile =
                LocalInterviewMeetupParticipant.ProfileSnapshot.from(hostUser)
                        .orElseThrow(() -> new BusinessException(ApiStatusCode.PROFILE_REQUIRED));
        Instant now = Instant.now();

        if (request.jobCategory().hasJobRole() && request.jobRole() == null) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "개발자 모임에는 직무(jobRole)가 필요합니다.");
        }
        if (!request.startsAt().isBefore(request.endsAt())) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "시작 시각(startsAt)은 종료 시각(endsAt)보다 이전이어야 합니다.");
        }
        if (request.recruitDeadline().isAfter(request.startsAt())) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "모집 마감 시각(recruitDeadline)은 시작 시각(startsAt) 이전이어야 합니다.");
        }
        if (!now.isBefore(request.recruitDeadline())) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "모집 마감 시각(recruitDeadline)이 이미 지났습니다.");
        }

        String normalizedFullAddress = request.fullAddress() != null && !request.fullAddress().isBlank()
                ? request.fullAddress().trim()
                : null;

        SpatialDistancePolicy.Coordinates approximate =
                approximateLocation(userId, request.latitude(), request.longitude());

        LocalInterviewMeetup meetup = LocalInterviewMeetup.builder()
                .host(hostUser)
                .title(request.title().trim())
                .description(request.description().trim())
                .jobCategory(request.jobCategory())
                .jobRole(request.jobCategory().hasJobRole() ? request.jobRole() : null)
                .interviewType(request.interviewType())
                .experienceLevel(request.experienceLevel())
                .locationStatus(request.locationStatus())
                .meetingType(request.meetingType())
                .placeName(request.placeName().trim())
                .addressLabel(request.addressLabel().trim())
                .fullAddress(normalizedFullAddress)
                .latitude(request.latitude())
                .longitude(request.longitude())
                .approximateLatitude(approximate.latitude())
                .approximateLongitude(approximate.longitude())
                .startsAt(request.startsAt())
                .endsAt(request.endsAt())
                .recruitDeadline(request.recruitDeadline())
                .currentParticipants(1)
                .maxParticipants(request.maxParticipants())
                .build();

        LocalInterviewMeetup savedMeetup = meetupRepository.save(meetup);
        participantRepository.save(
                LocalInterviewMeetupParticipant.createHost(savedMeetup, hostUser, hostProfile, now)
        );

        return new CreateLocalInterviewMeetupResponse(savedMeetup.getId().toString());
    }

    @Transactional
    public void cancelMeetup(UUID userId, UUID meetupId) {
        MeetupAccess access = accessService.openForUpdate(userId, meetupId);
        if (!accessPolicy.isGranted(access.relation(), MeetupPermission.CANCEL_MEETUP)) {
            throw new BusinessException(ApiStatusCode.FORBIDDEN, "방장만 모임을 취소할 수 있습니다.");
        }

        LocalInterviewMeetup meetup = access.meetup();
        if (meetup.isCancelled()) {
            return;
        }
        Instant now = Instant.now();
        if (meetup.hasStarted(now)) {
            throw new BusinessException(ApiStatusCode.VALIDATION_ERROR, "이미 시작한 모임은 취소할 수 없습니다.");
        }
        meetup.cancel(now);
    }

    @Transactional(readOnly = true)
    public GetMyLocalInterviewMeetupsResponse getMyMeetups(UUID userId) {
        Instant now = Instant.now();
        Set<UUID> blockedIds = blockRepository.findBlockedIds(userId);
        // 나를 차단한 방장의 모임은 거절된 모임으로 남긴다. 말없이 사라지면 약속 장소로 갈 수 있다.
        List<LocalInterviewMeetupParticipant> myParticipations = participantRepository.findAllByUserIdWithMeetup(userId)
                .stream()
                .filter(p -> !blockedIds.contains(p.getMeetup().getHost().getId())
                        || !accessPolicy.isHiddenByBlock(
                                p.getMeetup(), accessPolicy.relationOf(p.getMeetup(), userId, p), now))
                .toList();
        if (myParticipations.isEmpty()) {
            return new GetMyLocalInterviewMeetupsResponse(List.of());
        }

        List<UUID> hostedMeetupIds = myParticipations.stream()
                .filter(LocalInterviewMeetupParticipant::isHost)
                .map(p -> p.getMeetup().getId())
                .toList();

        Map<UUID, Integer> pendingCountByMeetupId = hostedMeetupIds.isEmpty()
                ? Map.of()
                : participantRepository.countByMeetupIdsAndStatus(hostedMeetupIds, MeetupParticipationStatus.PENDING)
                        .stream()
                        .collect(Collectors.toMap(
                                LocalInterviewMeetupParticipantRepository.MeetupPendingCountProjection::getMeetupId,
                                p -> Math.toIntExact(p.getCnt())
                        ));

        List<GetMyLocalInterviewMeetupsResponse.MyMeetupItem> items = myParticipations.stream()
                .map(p -> {
                    int pendingCount = p.isHost()
                            ? pendingCountByMeetupId.getOrDefault(p.getMeetup().getId(), 0)
                            : 0;
                    MeetupRelation relation = accessPolicy.relationOf(p.getMeetup(), userId, p);
                    return GetMyLocalInterviewMeetupsResponse.MyMeetupItem.of(
                            p, placeFor(p.getMeetup(), relation), pendingCount);
                })
                .toList();

        return new GetMyLocalInterviewMeetupsResponse(items);
    }

    /**
     * 정확한 장소를 볼 수 없는 사람에게 보낼 점을 정한다.
     * 같은 곳에서 열 때마다 새로 정하면 여러 모임의 점을 평균 내 실제 위치를 알아낼 수 있어, 방장이 전에 쓴 점을 다시 쓴다.
     */
    private SpatialDistancePolicy.Coordinates approximateLocation(UUID hostUserId, double latitude, double longitude) {
        return meetupRepository.findTop50ByHost_IdOrderByCreatedAtDesc(hostUserId).stream()
                .filter(previous -> spatialDistancePolicy.isSamePlace(
                        previous.getLatitude(), previous.getLongitude(), latitude, longitude))
                .map(previous -> new SpatialDistancePolicy.Coordinates(
                        previous.getApproximateLatitude(), previous.getApproximateLongitude()))
                .filter(point -> spatialDistancePolicy.isApproximationOf(point, latitude, longitude))
                .findFirst()
                .orElseGet(() -> spatialDistancePolicy.approximate(latitude, longitude, RANDOM));
    }

    private MeetupPlace placeFor(LocalInterviewMeetup meetup, MeetupRelation relation) {
        return MeetupPlace.of(meetup, accessPolicy.isGranted(relation, MeetupPermission.VIEW_EXACT_PLACE));
    }
}
