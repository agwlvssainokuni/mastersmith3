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
package cherry.mastersmith.target;

import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.ErrorCode;
import java.sql.SQLException;
import java.sql.SQLTimeoutException;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 対象DB の失敗を、エラー応答に直す。例外の文言には値が入ることがあるため、ログにも応答にも出さない。 */
public final class TargetErrors {

    private static final Logger log = LoggerFactory.getLogger(TargetErrors.class);

    /** 時間切れ・排他の待ちの上限・行き詰まり */
    private static final Set<String> TIMEOUT_STATES =
            Set.of("57014", "55P03", "40001", "40P01", "HYT00", "HYT01", "70100");

    private static final Set<Integer> TIMEOUT_CODES = Set.of(1205, 1213, 1317, 1969, 3024, 50200, 57014);

    private TargetErrors() {}

    public static ApiException of(SQLException e) {
        String state = e.getSQLState() == null ? "" : e.getSQLState();
        ErrorCode code;
        if (isTimeout(e)) {
            code = ErrorCode.TARGET_DB_TIMEOUT;
        } else if (state.startsWith("22")) {
            // 絞り込みの値が、対象DB の型に合わない
            code = ErrorCode.VALIDATION_FAILED;
        } else if (state.startsWith("42")) {
            // 表や列が無い。DSL を適用した後に、構造が変わっている
            code = ErrorCode.TARGET_DB_MISMATCH;
        } else {
            code = ErrorCode.TARGET_DB_UNAVAILABLE;
        }
        log.warn("対象DB の操作に失敗しました: SQLState {} 番号 {}", state, e.getErrorCode());
        return new ApiException(code);
    }

    /** 時間切れか、待ちの上限か */
    public static boolean isTimeout(SQLException e) {
        return e instanceof SQLTimeoutException
                || TIMEOUT_STATES.contains(String.valueOf(e.getSQLState()))
                || TIMEOUT_CODES.contains(e.getErrorCode());
    }
}
