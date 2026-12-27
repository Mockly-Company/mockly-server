package app.mockly.domain.meetup.repository;

import app.mockly.domain.meetup.entity.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LocalInterviewMeetupRepository extends JpaRepository<LocalInterviewMeetup, UUID> {

    // 검색은 누구에게나 어림한 위치로 한다. 실제 위치로 찾으면 여러 지점에서 검색해 장소를 알아낼 수 있다.
    String HAVERSINE_H_EXPR = """
            (
              SIN((m.approximateLatitude - :originLat) * 0.008726646259971648)
                * SIN((m.approximateLatitude - :originLat) * 0.008726646259971648)
              + :cosOriginLat * COS(m.approximateLatitude * 0.017453292519943295)
                * SIN((m.approximateLongitude - :originLng) * 0.008726646259971648)
                * SIN((m.approximateLongitude - :originLng) * 0.008726646259971648)
            )
            """;

    // 나를 차단한 방장의 모임도 내가 신청한 적이 있으면 남긴다. 그것만 사라지면 거절이 아니라 차단이라는 것이 드러난다.
    String BASE_BOUNDING_BOX_WHERE = """
            WHERE m.startsAt > :now
              AND m.cancelledAt IS NULL
              AND m.hiddenAt IS NULL
              AND m.approximateLatitude BETWEEN :minLat AND :maxLat
              AND m.approximateLongitude BETWEEN :minLng AND :maxLng
              AND (:jobCategory IS NULL OR m.jobCategory = :jobCategory)
              AND (:jobRole IS NULL OR m.jobRole = :jobRole)
              AND (:interviewType IS NULL OR m.interviewType = :interviewType)
              AND (:experienceLevel IS NULL OR m.experienceLevel = :experienceLevel)
              AND NOT EXISTS (
                  SELECT 1
                  FROM UserBlock b
                  WHERE (b.blocker.id = :viewerId AND b.blocked.id = m.host.id)
                     OR (b.blocker.id = m.host.id AND b.blocked.id = :viewerId
                         AND NOT EXISTS (
                             SELECT 1
                             FROM LocalInterviewMeetupParticipant p
                             WHERE p.meetup.id = m.id AND p.user.id = :viewerId
                         ))
              )
            """;

    @Query("""
            SELECT m
            FROM LocalInterviewMeetup m
            JOIN FETCH m.host
            WHERE m.id = :meetupId
            """)
    Optional<LocalInterviewMeetup> findByIdWithHost(@Param("meetupId") UUID meetupId);

    /** 모임 행만 잠근다. 방장을 함께 읽으면 방장의 사용자 행까지 잠겨 교착될 수 있다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM LocalInterviewMeetup m WHERE m.id = :meetupId")
    Optional<LocalInterviewMeetup> findByIdForUpdate(@Param("meetupId") UUID meetupId);

    /** 아직 시작하지 않은 모임 가운데 이 사람이 열었거나, 신청했거나, 확정된 모임을 id 순서로 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT m
            FROM LocalInterviewMeetup m
            WHERE m.startsAt > :now
              AND m.cancelledAt IS NULL
              AND m.id IN (
                  SELECT p.meetup.id
                  FROM LocalInterviewMeetupParticipant p
                  WHERE p.user.id = :userId
                    AND p.status IN (
                        app.mockly.domain.meetup.entity.MeetupParticipationStatus.PENDING,
                        app.mockly.domain.meetup.entity.MeetupParticipationStatus.APPROVED
                    )
              )
            ORDER BY m.id
            """)
    List<LocalInterviewMeetup> findUpcomingByMemberForUpdate(@Param("userId") UUID userId, @Param("now") Instant now);

    /** 아직 시작하지 않은 모임 가운데 한 사람이 열고 다른 사람이 신청했거나 확정된 모임을 id 순서로 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT m
            FROM LocalInterviewMeetup m
            WHERE m.startsAt > :now
              AND m.cancelledAt IS NULL
              AND m.host.id IN (:userId, :otherId)
              AND m.id IN (
                  SELECT p.meetup.id
                  FROM LocalInterviewMeetupParticipant p
                  WHERE p.user.id IN (:userId, :otherId)
                    AND p.host = FALSE
                    AND p.status IN (
                        app.mockly.domain.meetup.entity.MeetupParticipationStatus.PENDING,
                        app.mockly.domain.meetup.entity.MeetupParticipationStatus.APPROVED
                    )
              )
            ORDER BY m.id
            """)
    List<LocalInterviewMeetup> findUpcomingBetweenForUpdate(
            @Param("userId") UUID userId,
            @Param("otherId") UUID otherId,
            @Param("now") Instant now
    );

    List<LocalInterviewMeetup> findTop50ByHost_IdOrderByCreatedAtDesc(UUID hostUserId);

    @Query(
            value = "SELECT m FROM LocalInterviewMeetup m "
                    + BASE_BOUNDING_BOX_WHERE
                    + " ORDER BY m.startsAt ASC, m.id ASC",
            countQuery = "SELECT COUNT(m) FROM LocalInterviewMeetup m " + BASE_BOUNDING_BOX_WHERE
    )
    Page<LocalInterviewMeetup> searchInBounds(
            @Param("viewerId") UUID viewerId,
            @Param("now") Instant now,
            @Param("minLat") double minLat,
            @Param("maxLat") double maxLat,
            @Param("minLng") double minLng,
            @Param("maxLng") double maxLng,
            @Param("jobCategory") MeetupJobCategory jobCategory,
            @Param("jobRole") MeetupJobRole jobRole,
            @Param("interviewType") MeetupInterviewType interviewType,
            @Param("experienceLevel") MeetupExperienceLevel experienceLevel,
            Pageable pageable
    );

    @Query(
            value = "SELECT m FROM LocalInterviewMeetup m "
                    + BASE_BOUNDING_BOX_WHERE
                    + " AND " + HAVERSINE_H_EXPR + " <= :maxHaversineH "
                    + " ORDER BY " + HAVERSINE_H_EXPR + " ASC, m.startsAt ASC, m.id ASC",
            countQuery = "SELECT COUNT(m) FROM LocalInterviewMeetup m "
                    + BASE_BOUNDING_BOX_WHERE
                    + " AND " + HAVERSINE_H_EXPR + " <= :maxHaversineH"
    )
    Page<LocalInterviewMeetup> searchInRadiusOrderByDistance(
            @Param("viewerId") UUID viewerId,
            @Param("now") Instant now,
            @Param("minLat") double minLat,
            @Param("maxLat") double maxLat,
            @Param("minLng") double minLng,
            @Param("maxLng") double maxLng,
            @Param("originLat") double originLat,
            @Param("originLng") double originLng,
            @Param("cosOriginLat") double cosOriginLat,
            @Param("maxHaversineH") double maxHaversineH,
            @Param("jobCategory") MeetupJobCategory jobCategory,
            @Param("jobRole") MeetupJobRole jobRole,
            @Param("interviewType") MeetupInterviewType interviewType,
            @Param("experienceLevel") MeetupExperienceLevel experienceLevel,
            Pageable pageable
    );

    @Query(
            value = "SELECT m FROM LocalInterviewMeetup m "
                    + BASE_BOUNDING_BOX_WHERE
                    + " AND " + HAVERSINE_H_EXPR + " <= :maxHaversineH "
                    + " ORDER BY m.startsAt ASC, " + HAVERSINE_H_EXPR + " ASC, m.id ASC",
            countQuery = "SELECT COUNT(m) FROM LocalInterviewMeetup m "
                    + BASE_BOUNDING_BOX_WHERE
                    + " AND " + HAVERSINE_H_EXPR + " <= :maxHaversineH"
    )
    Page<LocalInterviewMeetup> searchInRadiusOrderByStartsAt(
            @Param("viewerId") UUID viewerId,
            @Param("now") Instant now,
            @Param("minLat") double minLat,
            @Param("maxLat") double maxLat,
            @Param("minLng") double minLng,
            @Param("maxLng") double maxLng,
            @Param("originLat") double originLat,
            @Param("originLng") double originLng,
            @Param("cosOriginLat") double cosOriginLat,
            @Param("maxHaversineH") double maxHaversineH,
            @Param("jobCategory") MeetupJobCategory jobCategory,
            @Param("jobRole") MeetupJobRole jobRole,
            @Param("interviewType") MeetupInterviewType interviewType,
            @Param("experienceLevel") MeetupExperienceLevel experienceLevel,
            Pageable pageable
    );
}
