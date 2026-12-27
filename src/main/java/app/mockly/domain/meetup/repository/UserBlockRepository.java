package app.mockly.domain.meetup.repository;

import app.mockly.domain.meetup.entity.UserBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface UserBlockRepository extends JpaRepository<UserBlock, UUID> {

    /** 둘 중 누구라도 상대를 차단했는지 */
    @Query("""
            SELECT COUNT(b) > 0
            FROM UserBlock b
            WHERE (b.blocker.id = :userId AND b.blocked.id = :otherId)
               OR (b.blocker.id = :otherId AND b.blocked.id = :userId)
            """)
    boolean existsBetween(@Param("userId") UUID userId, @Param("otherId") UUID otherId);

    boolean existsByBlockerIdAndBlockedId(UUID blockerId, UUID blockedId);

    List<UserBlock> findAllByBlockerIdOrderByCreatedAtDescIdDesc(UUID blockerId);

    @Query("SELECT b.blocked.id FROM UserBlock b WHERE b.blocker.id = :blockerId")
    Set<UUID> findBlockedIds(@Param("blockerId") UUID blockerId);

    /** 읽지 않고 바로 지운다. 읽고 나서 지우면 같은 차단을 동시에 두 번 풀 때 늦은 요청이 서버 오류가 된다. */
    @Modifying
    @Query("DELETE FROM UserBlock b WHERE b.id = :blockId AND b.blocker.id = :blockerId")
    int deleteByIdAndBlockerId(@Param("blockId") UUID blockId, @Param("blockerId") UUID blockerId);

    @Modifying
    @Query("DELETE FROM UserBlock b WHERE b.blocker.id = :userId OR b.blocked.id = :userId")
    void deleteAllByUserId(@Param("userId") UUID userId);
}
