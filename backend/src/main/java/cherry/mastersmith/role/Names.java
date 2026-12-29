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
package cherry.mastersmith.role;

import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import java.util.Locale;

/**
 * グループとロールの名前（ROL-001）。
 *
 * @param name 前後の空白を除いた名前
 * @param key 重なりを確かめるための鍵。大文字と小文字を区別しない
 * @param problem 名前として使えない理由。使えるなら null
 */
record Names(String name, String key, String problem) {

    private static final int MAX = 64;

    static Names of(String raw) {
        String name = raw == null ? "" : raw.strip();
        return new Names(name, key(name), problem(name));
    }

    static String key(String name) {
        // 大文字にしてから小文字にすると、どちらか一方だけでは同じにならない文字もそろう
        return name.toUpperCase(Locale.ROOT).toLowerCase(Locale.ROOT);
    }

    private static String problem(String name) {
        if (name.isEmpty()) {
            return FieldError.REQUIRED;
        }
        if (name.codePointCount(0, name.length()) > MAX) {
            return FieldError.TOO_LONG;
        }
        boolean broken = name.codePoints()
                .anyMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.SURROGATE);
        return broken || name.codePoints().noneMatch(Names::isVisible) ? FieldError.INVALID_CHARACTER : null;
    }

    private static boolean isVisible(int c) {
        return !Character.isWhitespace(c)
                && !Character.isSpaceChar(c)
                && Character.getType(c) != Character.FORMAT
                && Character.isDefined(c);
    }

    /** @throws ApiException 名前として使えないとき */
    static Names require(String raw) {
        Names names = of(raw);
        if (names.problem() != null) {
            throw ApiException.validation("name", names.problem());
        }
        return names;
    }
}
