package app.mockly.global.handler;

import app.mockly.global.common.ApiStatusCode;
import app.mockly.global.common.ApiResponse;
import app.mockly.global.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.stream.Collectors;

@Slf4j

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiResponse<Void>> handleAuthenticationException(AuthenticationException e) {
        if (e instanceof InsufficientAuthenticationException) {
            ApiStatusCode statusCode = ApiStatusCode.TOKEN_REQUIRED;
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error(statusCode.getCode(), statusCode.getMessage()));
        }
        ApiStatusCode statusCode = ApiStatusCode.UNAUTHORIZED;
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiResponse.error(statusCode.getCode(), statusCode.getMessage()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessDeniedException() {
        ApiStatusCode statusCode = ApiStatusCode.FORBIDDEN;
        return ResponseEntity
                .status(statusCode.getStatus())
                .body(ApiResponse.error(statusCode.getCode(), statusCode.getMessage()));
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException e) {
        ApiStatusCode statusCode = e.getStatusCode();
        return ResponseEntity
                .status(statusCode.getStatus())
                .body(ApiResponse.error(statusCode.getCode(), e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidationException(MethodArgumentNotValidException e) {
        String errorMessage = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining(", "));
        return ResponseEntity
                .status(ApiStatusCode.VALIDATION_ERROR.getStatus())
                .body(ApiResponse.error(
                        ApiStatusCode.VALIDATION_ERROR.getCode(),
                        errorMessage.isEmpty() ? ApiStatusCode.VALIDATION_ERROR.getMessage() : errorMessage
                ));
    }

    /** 읽을 수 없는 본문, 모르는 enum 값, UUID가 아닌 id */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Void>> handleMalformedRequest() {
        ApiStatusCode statusCode = ApiStatusCode.VALIDATION_ERROR;
        return ResponseEntity
                .status(statusCode.getStatus())
                .body(ApiResponse.error(statusCode.getCode(), "요청 형식이 올바르지 않습니다."));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNoResourceFoundException(NoResourceFoundException e) {
        ApiStatusCode statusCode = ApiStatusCode.RESOURCE_NOT_FOUND;
        return ResponseEntity
                .status(statusCode.getStatus())
                .body(ApiResponse.error(statusCode.getCode(), statusCode.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleException(Exception e) {
        log.error("Unexpected error occurred", e);
        return ResponseEntity
                .status(ApiStatusCode.INTERNAL_SERVER_ERROR.getStatus())
                .body(ApiResponse.error(
                        ApiStatusCode.INTERNAL_SERVER_ERROR.getCode(),
                        ApiStatusCode.INTERNAL_SERVER_ERROR.getMessage()
                ));
    }
}
