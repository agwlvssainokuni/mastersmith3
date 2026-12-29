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
package cherry.mastersmith.common.persistence;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import java.util.Locale;

/** 一部の文字での絞り込み。大文字と小文字を区別せず、記号はそのままの文字として探す。 */
public final class SearchText {

    private SearchText() {}

    public static Predicate contains(CriteriaBuilder builder, Expression<String> column, String text) {
        if (text.indexOf('\0') >= 0) {
            // PostgreSQL は、この文字を値として受け付けない
            return builder.disjunction();
        }
        String escaped = text.strip()
                .toLowerCase(Locale.ROOT)
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return builder.like(builder.lower(column), "%" + escaped + "%", '!');
    }
}
