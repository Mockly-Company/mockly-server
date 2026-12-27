package app.mockly.global.security;

import app.mockly.domain.auth.entity.UserRole;
import app.mockly.domain.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.function.Supplier;

/** 역할은 토큰에 넣지 않고 요청마다 DB에서 읽는다. 권한을 빼면 이미 나간 토큰도 바로 막힌다. */
@Component
@RequiredArgsConstructor
public class AdminAuthorizationManager implements AuthorizationManager<RequestAuthorizationContext> {

    private final UserRepository userRepository;

    @Override
    public AuthorizationDecision check(Supplier<Authentication> authentication, RequestAuthorizationContext context) {
        boolean isAdmin = authentication.get().getPrincipal() instanceof UUID userId
                && userRepository.existsByIdAndRoleAndDeletedAtIsNull(userId, UserRole.ADMIN);
        return new AuthorizationDecision(isAdmin);
    }
}
