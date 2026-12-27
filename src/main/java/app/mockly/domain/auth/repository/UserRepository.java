package app.mockly.domain.auth.repository;

import app.mockly.domain.auth.entity.OAuth2Provider;
import app.mockly.domain.auth.entity.User;
import app.mockly.domain.auth.entity.UserRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByProviderAndProviderId(OAuth2Provider provider, String providerId);

    Optional<User> findByEmail(String email);

    boolean existsByIdAndRoleAndDeletedAtIsNull(UUID userId, UserRole role);

    boolean existsByIdAndDeletedAtIsNullAndLocalInterviewSuspendedAtIsNull(UUID userId);

    boolean existsByIdAndDeletedAtIsNullAndLocalInterviewSuspendedAtIsNotNull(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id = :userId")
    Optional<User> findByIdForUpdate(UUID userId);

    /** 여러 사람을 잠글 때는 교착을 피하려고 언제나 id 순서로 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM User u WHERE u.id IN :userIds ORDER BY u.id")
    List<User> findAllByIdForUpdate(Collection<UUID> userIds);
}
