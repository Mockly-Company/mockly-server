package app.mockly.domain.meetup.repository;

import app.mockly.domain.meetup.entity.MeetupReport;
import app.mockly.domain.meetup.entity.MeetupReportStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MeetupReportRepository extends JpaRepository<MeetupReport, UUID> {

    @Query(
            value = """
                    SELECT r
                    FROM MeetupReport r
                    JOIN FETCH r.meetup
                    LEFT JOIN FETCH r.reportedUser
                    WHERE (:status IS NULL OR r.status = :status)
                    ORDER BY r.createdAt, r.id
                    """,
            countQuery = "SELECT COUNT(r) FROM MeetupReport r WHERE (:status IS NULL OR r.status = :status)"
    )
    Page<MeetupReport> findAllByStatusWithTarget(@Param("status") MeetupReportStatus status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM MeetupReport r WHERE r.id = :reportId")
    Optional<MeetupReport> findByIdForUpdate(@Param("reportId") UUID reportId);

    @Query("""
            SELECT r.reportedUser.id AS targetId, COUNT(DISTINCT r.reporter.id) AS reporterCount
            FROM MeetupReport r
            WHERE r.reportedUser.id IN :userIds
            GROUP BY r.reportedUser.id
            """)
    List<ReporterCountProjection> countReportersByUserIds(@Param("userIds") Collection<UUID> userIds);

    /** 모임 자체를 신고한 사람만 센다. */
    @Query("""
            SELECT r.meetup.id AS targetId, COUNT(DISTINCT r.reporter.id) AS reporterCount
            FROM MeetupReport r
            WHERE r.reportedUser IS NULL
              AND r.meetup.id IN :meetupIds
            GROUP BY r.meetup.id
            """)
    List<ReporterCountProjection> countReportersByMeetupIds(@Param("meetupIds") Collection<UUID> meetupIds);

    interface ReporterCountProjection {
        UUID getTargetId();

        long getReporterCount();
    }
}
