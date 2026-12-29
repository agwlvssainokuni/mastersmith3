/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package cherry.mastersmith.common.error;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** 例外をエラー応答に変える。応答に、例外の文言・SQL・スタックトレースを載せない（COM-002）。 */
@RestControllerAdvice
class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private final ProblemFactory problems;

    GlobalExceptionHandler(ProblemFactory problems) {
        this.problems = problems;
    }

    @ExceptionHandler
    ResponseEntity<Map<String, Object>> handle(ApiException e, HttpServletRequest request) {
        if (e.code().status().is5xxServerError()) {
            log.warn("{}", e.getMessage(), e.getCause());
        }
        return respond(request, e.code(), e.fieldErrors(), e.details());
    }

    @ExceptionHandler
    ResponseEntity<Map<String, Object>> handle(HttpMessageNotReadableException e, HttpServletRequest request) {
        return respond(request, ErrorCode.MALFORMED_REQUEST, List.of(), Map.of());
    }

    @ExceptionHandler
    ResponseEntity<Map<String, Object>> handle(MethodArgumentTypeMismatchException e, HttpServletRequest request) {
        return respond(request, ErrorCode.NOT_FOUND, List.of(), Map.of());
    }

    @ExceptionHandler
    ResponseEntity<Map<String, Object>> handle(AccessDeniedException e, HttpServletRequest request) {
        return respond(request, ErrorCode.ACCESS_DENIED, List.of(), Map.of());
    }

    @ExceptionHandler
    ResponseEntity<Map<String, Object>> handle(Exception e, HttpServletRequest request) {
        if (e instanceof ErrorResponse response && response.getStatusCode().is4xxClientError()) {
            return respond(request, codeOf(response.getStatusCode()), List.of(), Map.of());
        }
        log.error("想定外の失敗", e);
        return respond(request, ErrorCode.INTERNAL_ERROR, List.of(), Map.of());
    }

    private static ErrorCode codeOf(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            case 413 -> ErrorCode.PAYLOAD_TOO_LARGE;
            case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
            default -> ErrorCode.VALIDATION_FAILED;
        };
    }

    private ResponseEntity<Map<String, Object>> respond(
            HttpServletRequest request, ErrorCode code, List<FieldError> fieldErrors, Map<String, Object> details) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        if (code == ErrorCode.TARGET_DB_UNAVAILABLE) {
            headers.set(HttpHeaders.RETRY_AFTER, "5");
        }
        return new ResponseEntity<>(problems.create(request, code, fieldErrors, details), headers, code.status());
    }
}
