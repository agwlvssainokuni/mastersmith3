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

import java.util.List;
import java.util.Map;

/** エラー応答にする例外。画面に見せてよい情報だけを持つ。 */
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final transient List<FieldError> fieldErrors;
    private final transient Map<String, Object> details;

    public ApiException(ErrorCode code, List<FieldError> fieldErrors, Map<String, Object> details, Throwable cause) {
        super(code.name() + (details.isEmpty() ? "" : " " + details), cause);
        this.code = code;
        this.fieldErrors = List.copyOf(fieldErrors);
        this.details = Map.copyOf(details);
    }

    public ApiException(ErrorCode code) {
        this(code, List.of(), Map.of(), null);
    }

    public ApiException(ErrorCode code, Throwable cause) {
        this(code, List.of(), Map.of(), cause);
    }

    public static ApiException notFound() {
        return new ApiException(ErrorCode.NOT_FOUND);
    }

    /** 今の状態ではできない（COM-004 の CONFLICT）。 */
    public static ApiException conflict(String reason) {
        return new ApiException(ErrorCode.CONFLICT, List.of(), Map.of("reason", reason), null);
    }

    public static ApiException validation(List<FieldError> fieldErrors) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, fieldErrors, Map.of(), null);
    }

    public static ApiException validation(String field, String reason) {
        return validation(List.of(new FieldError(field, reason)));
    }

    public ErrorCode code() {
        return code;
    }

    public List<FieldError> fieldErrors() {
        return fieldErrors;
    }

    public Map<String, Object> details() {
        return details;
    }
}
