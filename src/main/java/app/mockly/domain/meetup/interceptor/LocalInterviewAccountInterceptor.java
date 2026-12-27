package app.mockly.domain.meetup.interceptor;

import app.mockly.domain.auth.repository.UserRepository;
import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.UUID;

/** 정지됐거나 탈퇴한 계정을 막는다. 토큰은 정지하거나 탈퇴한 뒤에도 만료될 때까지 남아 있다. */
@Component
@RequiredArgsConstructor
public class LocalInterviewAccountInterceptor implements HandlerInterceptor {

    private final UserRepository userRepository;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !(authentication.getPrincipal() instanceof UUID userId)
                || userRepository.existsByIdAndDeletedAtIsNullAndLocalInterviewSuspendedAtIsNull(userId)) {
            return true;
        }
        throw new BusinessException(userRepository.existsByIdAndDeletedAtIsNullAndLocalInterviewSuspendedAtIsNotNull(userId)
                ? ApiStatusCode.LOCAL_INTERVIEW_SUSPENDED
                : ApiStatusCode.USER_NOT_FOUND);
    }
}
