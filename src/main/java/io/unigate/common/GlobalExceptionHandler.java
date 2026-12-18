package io.unigate.common;

import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 全局异常处理：管理面返回 R 包装，数据面返回 OpenAI 风格 error。 */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Object> handleApi(ApiException e) {
        log.warn("ApiException: status={}, msg={}", e.getStatus(), e.getMessage());
        return ResponseEntity.status(e.getStatus()).body(errorBody(e.getStatus(), e.getMessage(), e.getType()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ResponseEntity<Object> handleValidation(Exception e) {
        return ResponseEntity.badRequest().body(errorBody(400, "参数校验失败: " + e.getMessage(), null));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleOther(Exception e) {
        log.error("Unhandled exception", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(errorBody(500, "服务器内部错误: " + e.getMessage(), null));
    }

    private Map<String, Object> errorBody(int status, String message, String type) {
        Map<String, Object> map = new HashMap<>();
        Map<String, Object> err = new HashMap<>();
        err.put("message", message);
        err.put("type", type == null ? "unigate_error" : type);
        err.put("code", status);
        map.put("error", err);
        return map;
    }
}
