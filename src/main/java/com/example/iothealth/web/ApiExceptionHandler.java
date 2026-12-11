package com.example.iothealth.web;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/**
 * 把异常翻译成明确的 HTTP 状态码，方便用 curl 观察行为。
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    /** 参数不合法 -> 400 */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of(
                "error", "BAD_REQUEST",
                "message", String.valueOf(e.getMessage())));
    }

    /** 下游不可用（MQTT broker / Cassandra）-> 503 */
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, String>> unavailable(IllegalStateException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
                "error", "DEPENDENCY_UNAVAILABLE",
                "message", String.valueOf(e.getMessage())));
    }
}
