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
package cherry.mastersmith.user;

import cherry.mastersmith.common.error.FieldError;
import java.util.List;
import java.util.Set;

/** 利用者の項目の入力の決まり（USR-001）。誤りは errors に足し、そろえた値を返す。 */
public final class UserInput {

    public static final Set<String> LANGUAGES = Set.of("ja", "en");

    /** 氏名の長さの上限 */
    public static final int MAX_NAME = 100;

    private UserInput() {}

    public static String email(String raw, List<FieldError> errors) {
        String email = Emails.normalize(raw);
        if (email.isEmpty()) {
            errors.add(new FieldError("email", FieldError.REQUIRED));
        } else if (!Emails.isValid(email)) {
            errors.add(new FieldError("email", FieldError.INVALID_VALUE));
        }
        return email;
    }

    public static String displayName(String raw, List<FieldError> errors) {
        String name = raw == null ? "" : raw.strip();
        if (name.isEmpty()) {
            errors.add(new FieldError("displayName", FieldError.REQUIRED));
        } else if (name.length() > MAX_NAME) {
            errors.add(new FieldError("displayName", FieldError.TOO_LONG));
        } else if (name.chars().anyMatch(Character::isISOControl)) {
            errors.add(new FieldError("displayName", FieldError.INVALID_CHARACTER));
        }
        return name;
    }

    /** 決まった値のどれかを選ぶ項目 */
    public static String choice(String field, String value, Set<String> choices, List<FieldError> errors) {
        if (value == null || value.isEmpty()) {
            errors.add(new FieldError(field, FieldError.REQUIRED));
        } else if (!choices.contains(value)) {
            errors.add(new FieldError(field, FieldError.INVALID_VALUE));
        }
        return value;
    }
}
