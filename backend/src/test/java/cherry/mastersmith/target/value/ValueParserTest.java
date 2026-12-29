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

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.target.Product;
import cherry.mastersmith.target.ValueType;
import java.math.BigDecimal;
import java.math.BigInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 値の検証（REC-022）。 */
class ValueParserTest {

    private static ColumnType mysql(String name) {
        return ColumnType.of(Product.MYSQL.dialect(), name, null, null, null, false);
    }

    private static ColumnType postgresql(String name) {
        return ColumnType.of(Product.POSTGRESQL.dialect(), name, null, null, null, false);
    }

    private static String reason(ColumnType column, String text) {
        ValueParser.Result result = ValueParser.parse(column, text);
        return result.isValid() ? "OK" : result.reason();
    }

    @ParameterizedTest
    @CsvSource({
        "int4, 2147483647, OK",
        "int4, 2147483648, OUT_OF_RANGE",
        "int8, 9223372036854775807, OK",
        "int8, 9223372036854775808, OUT_OF_RANGE",
        // 符号の分からない名前は、広い範囲で受ける
        "INT, -2147483648, OK",
        "INT, 4294967295, OK",
        "INT, 4294967296, OUT_OF_RANGE",
        "tinyint, -128, OK",
        "tinyint, -129, OUT_OF_RANGE",
        "int(10) unsigned, -1, OUT_OF_RANGE",
        "BIGINT UNSIGNED, 18446744073709551615, OK",
        "BIGINT UNSIGNED, -1, OUT_OF_RANGE",
        "TINYINT UNSIGNED, 255, OK",
        "TINYINT UNSIGNED, 256, OUT_OF_RANGE",
        "MEDIUMINT, 16777215, OK",
        "year, 2026, OK",
        "year, -1, OUT_OF_RANGE",
        "int4, 1.5, INVALID_VALUE",
        "int4, １, INVALID_VALUE",
        "int4, 1e3, INVALID_VALUE",
    })
    void 整数は_型の範囲で確かめる(String type, String text, String expected) {
        assertThat(reason(type.matches("int[48]") ? postgresql(type) : mysql(type), text))
                .isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "1234567890.12, OK",
        "1234567890.120, OK",
        "0.123, TOO_MANY_DIGITS",
        "12345678901, OUT_OF_RANGE",
        "-.5, OK",
        "1e9, OK",
        "1e10, OUT_OF_RANGE",
        "1e999999999, INVALID_VALUE",
        "NaN, INVALID_VALUE",
        "'1,000', INVALID_VALUE",
    })
    void 小数は_桁数で確かめる(String text, String expected) {
        assertThat(reason(postgresql("numeric(12,2)"), text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "date, 2026-02-28, OK",
        "date, 2026-02-29, INVALID_VALUE",
        "date, 26-02-28, INVALID_VALUE",
        "date, +12026-02-28, INVALID_VALUE",
        "time, 23:59:59, OK",
        "time, 24:00:00, INVALID_VALUE",
        "timestamp(3), 2026-12-27T09:30:00.123, OK",
        "timestamp(3), 2026-12-27 09:30:00, OK",
        "timestamp(3), 2026-12-27T09:30:00.1234, TOO_MANY_DIGITS",
        "timestamp(3), 2026-12-27T09:30:00Z, INVALID_VALUE",
        "timestamp(3) with time zone, 2026-12-27T00:30:00Z, OK",
        "timestamptz, 2026-12-27T00:30:00, INVALID_VALUE",
        "bool, true, OK",
        "bool, 1, INVALID_VALUE",
        "uuid, 0b0c0d0e-0000-4000-8000-0000000000ff, OK",
        "uuid, 0b0c0d0e, INVALID_VALUE",
        "timetz, 09:30:00+09:00, OK",
        "timetz, 09:30, OK",
        "timetz, 09:30:00 Tokyo, INVALID_VALUE",
        "bytea, x, NOT_ALLOWED",
        "jsonb, {}, NOT_ALLOWED",
    })
    void ほかの型(String type, String text, String expected) {
        assertThat(reason(postgresql(type), text)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "MYSQL, tinyint(1), false, BOOLEAN",
        "MYSQL, tinyint, true, BOOLEAN",
        "MYSQL, tinyint, false, INTEGER",
        "MARIADB, bit(1), false, BOOLEAN",
        "MARIADB, bit(8), false, BINARY",
        "MYSQL, int(10) unsigned, false, INTEGER",
        "MYSQL, timestamp, false, DATETIME_TZ",
        "MYSQL, 'enum(''a'',''b'')', false, STRING",
        "MYSQL, geometry, false, BINARY",
        "MARIADB, uuid, false, UUID",
        "POSTGRESQL, timestamp, false, DATETIME",
        "POSTGRESQL, timestamp(3) with time zone, false, DATETIME_TZ",
        "POSTGRESQL, timetz, false, TIME_TZ",
        "POSTGRESQL, time(3) with time zone, false, TIME_TZ",
        "POSTGRESQL, character varying(20), false, STRING",
        "POSTGRESQL, _int4, false, OTHER",
    })
    void 型の分類は_名前と対象DB_の種類で決まる(Product product, String name, boolean booleanInput, ValueType expected) {
        assertThat(ColumnType.of(product.dialect(), name, null, null, null, booleanInput)
                        .valueType())
                .isEqualTo(expected);
    }

    @Test
    void 文字数は_Unicode_の文字で数え_空の文字は文字の列だけで残る() {
        ColumnType text = ColumnType.of(Product.MYSQL.dialect(), "varchar", 3, null, null, false);
        assertThat(reason(text, "𠮷野家")).isEqualTo("OK");
        assertThat(reason(text, "𠮷野家だ")).isEqualTo("TOO_LONG");
        assertThat(reason(text, "a\0")).isEqualTo("INVALID_CHARACTER");
        assertThat(ValueParser.parse(text, "").value()).isEqualTo("");
        assertThat(ValueParser.parse(text, null)).isEqualTo(new ValueParser.Result(null, null));
        assertThat(ValueParser.parse(mysql("date"), "")).isEqualTo(new ValueParser.Result(null, null));
    }

    @Test
    void 数は_書き方が違っても同じとみなす() {
        assertThat(ValueParser.same(new BigDecimal("1.0"), new BigDecimal("1"))).isTrue();
        assertThat(ValueParser.same(BigInteger.ONE, BigInteger.TWO)).isFalse();
    }
}
