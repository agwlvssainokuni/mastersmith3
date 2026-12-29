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
package cherry.mastersmith.target.value;

import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.target.ValueType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.util.UUID;
import java.util.regex.Pattern;

/** 文字の形（REC-003）の値を、列に合う Java の値に直す。合わなければ理由を返す。 */
public final class ValueParser {

    /** @param reason 合わない理由（COM-003）。合えば null @param value 合わないときと、NULL のときは null */
    public record Result(Object value, String reason) {

        public boolean isValid() {
            return reason == null;
        }
    }

    private static final Pattern INTEGER = Pattern.compile("[+-]?[0-9]{1,100}");
    /** 指数を大きくすると、文字にしたときに途方もない長さになるため、桁を抑える */
    private static final Pattern DECIMAL =
            Pattern.compile("[+-]?([0-9]{1,400}(\\.[0-9]{0,400})?|\\.[0-9]{1,400})([eE][+-]?[0-9]{1,3})?");

    private static final Pattern UUID_FORM = Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");
    private static final Pattern YEAR = Pattern.compile("[0-9]{4}-.*");

    /** 時刻の後ろの時差 */
    private static final Pattern OFFSET = Pattern.compile("(Z|[+-][0-9]{2}:[0-9]{2})$");

    private ValueParser() {}

    /** 空の文字は、文字の列ならそのまま、ほかの型なら NULL とする（REC-022）。 */
    public static Result parse(ColumnType column, String text) {
        if (text == null || (text.isEmpty() && column.valueType() != ValueType.STRING)) {
            return new Result(null, null);
        }
        return switch (column.valueType()) {
            case STRING -> string(column, text);
            case INTEGER -> integer(column, text);
            case DECIMAL -> decimal(column, text);
            case BOOLEAN -> text.equals("true") || text.equals("false") ? valid(Boolean.valueOf(text)) : invalid();
            case UUID -> UUID_FORM.matcher(text).matches() ? valid(UUID.fromString(text)) : invalid();
            case DATE, TIME, DATETIME, DATETIME_TZ, TIME_TZ -> temporal(column, text);
            case BINARY, OTHER -> new Result(null, FieldError.NOT_ALLOWED);
        };
    }

    /**
     * 行を指す主キーの値。入力はできない型（列挙型など）でも、値の一致で比べられれば、読んだ文字のままで行を指せる。
     */
    public static Result parseKey(ColumnType column, String text) {
        if (column.valueType() != ValueType.OTHER || !column.comparable() || text == null) {
            return parse(column, text);
        }
        return text.indexOf('\0') >= 0 ? new Result(null, FieldError.INVALID_CHARACTER) : valid(text);
    }

    private static Result valid(Object value) {
        return new Result(value, null);
    }

    private static Result invalid() {
        return new Result(null, FieldError.INVALID_VALUE);
    }

    private static Result string(ColumnType column, String text) {
        if (text.indexOf('\0') >= 0) {
            return new Result(null, FieldError.INVALID_CHARACTER);
        }
        return column.maxLength() != null && text.codePointCount(0, text.length()) > column.maxLength()
                ? new Result(null, FieldError.TOO_LONG)
                : valid(text);
    }

    private static Result integer(ColumnType column, String text) {
        if (!INTEGER.matcher(text).matches()) {
            return invalid();
        }
        BigInteger value = new BigInteger(text);
        return value.compareTo(column.min()) < 0 || value.compareTo(column.max()) > 0
                ? new Result(null, FieldError.OUT_OF_RANGE)
                : valid(value);
    }

    private static Result decimal(ColumnType column, String text) {
        if (!DECIMAL.matcher(text).matches()) {
            return invalid();
        }
        BigDecimal value = new BigDecimal(text);
        if (column.precision() != null) {
            int scale = column.scale() == null ? 0 : column.scale();
            BigDecimal stripped = value.stripTrailingZeros();
            if (stripped.scale() > scale) {
                return new Result(null, FieldError.TOO_MANY_DIGITS);
            }
            if (stripped.precision() - stripped.scale() > column.precision() - scale) {
                return new Result(null, FieldError.OUT_OF_RANGE);
            }
        }
        return valid(value);
    }

    private static Result temporal(ColumnType column, String text) {
        boolean hasDate = column.valueType() != ValueType.TIME && column.valueType() != ValueType.TIME_TZ;
        if (hasDate && !YEAR.matcher(text).matches()) {
            return invalid();
        }
        try {
            Object value = switch (column.valueType()) {
                case DATE -> LocalDate.parse(text);
                case TIME -> LocalTime.parse(text);
                // 時差を書いていなければ、UTC とみなす
                case TIME_TZ -> OffsetTime.parse(OFFSET.matcher(text).find() ? text : text + "Z");
                case DATETIME -> LocalDateTime.parse(text.replace(' ', 'T'));
                default -> OffsetDateTime.parse(text.replace(' ', 'T'));
            };
            return fractionDigits(text) > (column.scale() == null ? 9 : column.scale())
                    ? new Result(null, FieldError.TOO_MANY_DIGITS)
                    : valid(value);
        } catch (DateTimeException e) {
            return invalid();
        }
    }

    /** 秒の小数の桁数。末尾の 0 は数えない */
    private static int fractionDigits(String text) {
        int dot = text.indexOf('.');
        if (dot < 0) {
            return 0;
        }
        String digits = text.substring(dot + 1).replaceAll("[^0-9].*$", "").replaceAll("0+$", "");
        return digits.length();
    }

    /** 同じ値か。数の書き方（1 と 1.0）や、時点の時差の書き方が違っても、同じとみなす。 */
    public static boolean same(Object a, Object b) {
        return switch (a) {
            case BigDecimal x when b instanceof BigDecimal y -> x.compareTo(y) == 0;
            case OffsetDateTime x when b instanceof OffsetDateTime y -> x.isEqual(y);
            default -> a.equals(b);
        };
    }
}
