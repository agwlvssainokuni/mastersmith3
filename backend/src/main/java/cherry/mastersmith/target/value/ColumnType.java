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

import cherry.mastersmith.target.ValueType;
import cherry.mastersmith.target.dialect.Dialect;
import java.math.BigInteger;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DSL に書いてある型から決めた、値の扱い（REC-004）。
 *
 * @param baseName 小文字にして、かっこの中と {@code unsigned} を除いた型の名前
 * @param maxLength 文字の列の最大の文字数。分からなければ null
 * @param precision 小数の列の全体の桁数。分からなければ null
 * @param scale 小数の列の、小数の桁数。日時の列では秒の小数の桁数。分からなければ null
 * @param min 整数の列に入る最小の値。整数でなければ null
 * @param max 整数の列に入る最大の値。整数でなければ null
 */
public record ColumnType(
        String baseName,
        ValueType valueType,
        Integer maxLength,
        Integer precision,
        Integer scale,
        BigInteger min,
        BigInteger max,
        boolean comparable) {

    /** {@code int(10) unsigned} や {@code timestamp(3) with time zone} の形 */
    private static final Pattern SIZED = Pattern.compile("[^(]*\\(\\s*(\\d{1,9})\\s*(?:,\\s*(\\d{1,9})\\s*)?\\).*");

    /** 秒の小数は、どの DB でも 6 桁まで */
    private static final int MAX_FRACTION = 6;

    /** @param booleanInput 入力部品が真偽のものか */
    public static ColumnType of(
            Dialect dialect, String name, Integer length, Integer precision, Integer scale, boolean booleanInput) {
        String text = name.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        Matcher matcher = SIZED.matcher(text);
        boolean sized = matcher.matches();
        String words = text.replaceAll("\\([^)]*\\)", " ");
        boolean unsigned = (" " + words + " ").contains(" unsigned ");
        String base = words.replaceAll("\\b(unsigned|signed|zerofill)\\b", " ")
                .strip()
                .replaceAll("\\s+", " ");
        Integer first = sized ? Integer.valueOf(matcher.group(1)) : null;
        Integer second = sized && matcher.group(2) != null ? Integer.valueOf(matcher.group(2)) : null;
        Integer width = first != null ? first : precision != null && !base.equals("tinyint") ? precision : length;
        ValueType type = dialect.classify(base, width, booleanInput);
        return new ColumnType(
                base,
                type,
                type == ValueType.STRING ? positive(first != null ? first : length) : null,
                type == ValueType.DECIMAL && isExact(base) ? positive(first != null ? first : precision) : null,
                switch (type) {
                    case DECIMAL -> first != null ? second : scale;
                    case TIME, DATETIME, DATETIME_TZ, TIME_TZ ->
                        first == null && precision == null
                                ? null
                                : Math.min(MAX_FRACTION, first != null ? first : precision);
                    default -> null;
                },
                type == ValueType.INTEGER ? min(base, unsigned) : null,
                type == ValueType.INTEGER ? max(base, unsigned, dialect.maybeUnsigned()) : null,
                type != ValueType.BINARY && !dialect.incomparableTypes().contains(base));
    }

    /** {@code float(24)} などのかっこの中は、10 進の桁数ではない。 */
    private static boolean isExact(String base) {
        return base.equals("decimal") || base.equals("dec") || base.equals("fixed") || base.equals("numeric");
    }

    private static Integer positive(Integer value) {
        return value != null && value > 0 ? value : null;
    }

    private static BigInteger min(String base, boolean unsigned) {
        return unsigned || base.equals("year")
                ? BigInteger.ZERO
                : BigInteger.TWO.pow(bits(base) - 1).negate();
    }

    private static BigInteger max(String base, boolean unsigned, boolean maybeUnsigned) {
        boolean signed = !unsigned && !maybeUnsigned;
        return BigInteger.TWO.pow(signed ? bits(base) - 1 : bits(base)).subtract(BigInteger.ONE);
    }

    private static int bits(String base) {
        return switch (base) {
            case "tinyint" -> 8;
            case "smallint", "int2", "smallserial", "year" -> 16;
            case "mediumint" -> 24;
            case "bigint", "int8", "bigserial" -> 64;
            default -> 32;
        };
    }
}
