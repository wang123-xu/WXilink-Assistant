package dev.wxassistant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.util.Map;

@RestControllerAdvice
public class ApiErrors {

    private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, String>> apiError(ApiException error) {
        return response(error.status(), error.getMessage());
    }

    @ExceptionHandler({
        BindException.class, HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
        ServletRequestBindingException.class, MissingServletRequestPartException.class
    })
    ResponseEntity<Map<String, String>> invalidRequest(Exception error) {
        return response(400, "请求参数无效，请检查后重试。");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, String>> fileTooLarge() {
        return response(413, "文件大小不能超过 10 MB。");
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Map<String, String>> forbidden() {
        return response(403, "当前账户没有执行此操作的权限。");
    }

    @ExceptionHandler(DataAccessResourceFailureException.class)
    ResponseEntity<Map<String, String>> unavailable(Exception error) {
        log.warn("Data store unavailable: {}", error.getClass().getSimpleName());
        return response(503, "服务暂时不可用，请稍后重试。");
    }

    private ResponseEntity<Map<String, String>> response(int status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }
}
