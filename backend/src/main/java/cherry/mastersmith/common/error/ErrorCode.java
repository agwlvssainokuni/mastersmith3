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

import java.util.Locale;
import org.springframework.http.HttpStatus;

/** エラー応答の {@code code}（COM-004）。見出しと説明は {@code i18n/messages*.properties} に置く。 */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST),
    AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED),
    AUTHENTICATION_FAILED(HttpStatus.UNAUTHORIZED),
    REFRESH_FAILED(HttpStatus.UNAUTHORIZED),
    REFRESH_CONFLICT(HttpStatus.CONFLICT),
    ACCESS_DENIED(HttpStatus.FORBIDDEN),
    ORIGIN_NOT_ALLOWED(HttpStatus.FORBIDDEN),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS),
    CONFLICT(HttpStatus.CONFLICT),
    REVISION_CHANGED(HttpStatus.CONFLICT),
    CHANGES_REJECTED(HttpStatus.CONFLICT),
    DSL_INVALID(HttpStatus.UNPROCESSABLE_CONTENT),
    DSL_BUSY(HttpStatus.SERVICE_UNAVAILABLE),
    TARGET_DB_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE),
    TARGET_DB_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),
    TARGET_DB_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT),
    TARGET_DB_MISMATCH(HttpStatus.CONFLICT),
    RESULT_UNKNOWN(HttpStatus.SERVICE_UNAVAILABLE),
    MAIL_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    String messageKey(String part) {
        return "error." + name().toLowerCase(Locale.ROOT) + "." + part;
    }
}
