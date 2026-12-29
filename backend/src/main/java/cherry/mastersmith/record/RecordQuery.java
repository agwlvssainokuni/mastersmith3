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
package cherry.mastersmith.record;

import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.target.ValueType;
import cherry.mastersmith.target.dialect.Dialect;
import cherry.mastersmith.target.value.ValueParser;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 絞り込みと並び（REC-002・REC-011）。条件は、すべて「かつ」でつなぐ。 */
record RecordQuery(List<Condition> conditions, List<Sort> sort) {

    enum Operator {
        EQ,
        NE,
        LT,
        LE,
        GT,
        GE,
        BETWEEN,
        IN,
        CONTAINS,
        NOT_CONTAINS,
        STARTS_WITH,
        ENDS_WITH,
        IS_NULL,
        IS_NOT_NULL
    }

    /** @param values 演算子が要る数だけの値。{@code IN} は1つ以上 */
    record Condition(String column, Operator operator, List<String> values) {}

    record Sort(String column, boolean descending) {}

    private static final int MAX_CONDITIONS = 50;
    private static final int MAX_IN = 500;

    private static final Set<Operator> NULLS = EnumSet.of(Operator.IS_NULL, Operator.IS_NOT_NULL);
    private static final Set<Operator> TEXT =
            EnumSet.of(Operator.CONTAINS, Operator.NOT_CONTAINS, Operator.STARTS_WITH, Operator.ENDS_WITH);
    private static final Set<Operator> ORDERED =
            EnumSet.of(Operator.LT, Operator.LE, Operator.GT, Operator.GE, Operator.BETWEEN);

    RecordQuery {
        conditions = conditions == null ? List.of() : conditions;
        sort = sort == null ? List.of() : sort;
    }

    /** 大小を比べられる型か */
    static boolean isOrdered(ValueType type) {
        return switch (type) {
            case INTEGER, DECIMAL, DATE, TIME, DATETIME, DATETIME_TZ, TIME_TZ -> true;
            case STRING, BOOLEAN, UUID, BINARY, OTHER -> false;
        };
    }

    /** 並びや条件に使ってよい列か */
    static boolean isComparable(RecordColumn column) {
        return column.readable() && column.type().comparable();
    }

    static Set<Operator> operatorsOf(RecordColumn column) {
        if (!column.readable()) {
            return Set.of();
        }
        EnumSet<Operator> result = EnumSet.copyOf(NULLS);
        if (isComparable(column)) {
            result.add(Operator.EQ);
            result.add(Operator.IN);
            if (column.valueType() != ValueType.OTHER) {
                result.add(Operator.NE);
            }
        }
        if (column.valueType() == ValueType.STRING) {
            result.addAll(TEXT);
        } else if (isOrdered(column.valueType())) {
            result.addAll(ORDERED);
        }
        return result;
    }

    /** @return {@code WHERE} から始まる句。条件が無ければ空 */
    Sql whereClause(RecordTable table) {
        if (conditions.size() > MAX_CONDITIONS) {
            throw ApiException.validation("conditions", FieldError.OUT_OF_RANGE);
        }
        List<FieldError> errors = new ArrayList<>();
        Sql result = new Sql();
        for (int i = 0; i < conditions.size(); i++) {
            Sql part = condition(table, conditions.get(i), "conditions[" + i + "]", errors);
            result.append(result.isEmpty() ? " WHERE " : " AND ").append(part);
        }
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        return result;
    }

    private static Sql condition(RecordTable table, Condition condition, String path, List<FieldError> errors) {
        RecordColumn column = condition == null
                ? null
                : table.column(condition.column())
                        .filter(RecordColumn::readable)
                        .orElse(null);
        if (column == null) {
            errors.add(new FieldError(path + ".column", FieldError.NOT_ALLOWED));
            return new Sql();
        }
        return condition(table.dialect(), column, condition, path, errors);
    }

    /** 誤りがあれば errors に足し、空の SQL を返す。 */
    static Sql condition(
            Dialect dialect, RecordColumn column, Condition condition, String path, List<FieldError> errors) {
        Operator operator = condition.operator();
        if (operator == null || !operatorsOf(column).contains(operator)) {
            errors.add(new FieldError(path + ".operator", FieldError.NOT_ALLOWED));
            return new Sql();
        }
        List<String> texts = NULLS.contains(operator) || condition.values() == null ? List.of() : condition.values();
        String reason = checkCount(operator, texts.size());
        List<Object> parsedValues = new ArrayList<>();
        for (String text : texts) {
            ValueParser.Result parsed = parse(column, text);
            if (parsed.value() == null) {
                reason = parsed.reason() == null ? FieldError.REQUIRED : parsed.reason();
            }
            // 時差つきの時刻は、同じ時点を指すかで比べる（operand も UTC に直す）
            parsedValues.add(
                    parsed.value() instanceof OffsetTime time
                            ? time.withOffsetSameInstant(ZoneOffset.UTC)
                            : parsed.value());
        }
        if (reason != null) {
            errors.add(new FieldError(path + ".values", reason));
            return new Sql();
        }
        return sql(dialect, column, operator, parsedValues);
    }

    /** 文字の長さは、列の上限を超えていても探してよい（当たらないだけ）。 */
    private static ValueParser.Result parse(RecordColumn column, String text) {
        boolean asText = column.valueType() == ValueType.STRING || column.valueType() == ValueType.OTHER;
        return asText && text != null
                ? new ValueParser.Result(text, text.indexOf('\0') >= 0 ? FieldError.INVALID_CHARACTER : null)
                : ValueParser.parse(column.type(), text);
    }

    private static String checkCount(Operator operator, int count) {
        return switch (operator) {
            case IS_NULL, IS_NOT_NULL -> null;
            case BETWEEN -> count == 2 ? null : FieldError.REQUIRED;
            case IN -> count == 0 ? FieldError.REQUIRED : count > MAX_IN ? FieldError.OUT_OF_RANGE : null;
            default -> count == 1 ? null : FieldError.REQUIRED;
        };
    }

    /** 文字として比べる列の式。列挙型なども、画面に出している文字のまま比べる */
    static String operand(Dialect dialect, RecordColumn column) {
        String quoted = dialect.quote(column.name());
        return switch (column.valueType()) {
            case STRING -> dialect.textOperand(quoted, column.type().baseName());
            case OTHER -> dialect.castToText(quoted);
            case TIME_TZ -> "(" + quoted + " AT TIME ZONE 'UTC')";
            default -> quoted;
        };
    }

    private static Sql sql(Dialect dialect, RecordColumn meta, Operator operator, List<Object> values) {
        // NULL かどうかだけなら、文字に直さない
        String column = NULLS.contains(operator) ? dialect.quote(meta.name()) : operand(dialect, meta);
        Sql sql = new Sql();
        return switch (operator) {
            case IS_NULL -> sql.append(column + " IS NULL");
            case IS_NOT_NULL -> sql.append(column + " IS NOT NULL");
            case EQ -> sql.append(column + " = ").value(values.getFirst());
            // SQL の <> は NULL の行を除くが、「等しくない」を選んだ人は、空の行も出ると思っている
            case NE ->
                sql.append("(" + column + " <> ").value(values.getFirst()).append(" OR " + column + " IS NULL)");
            case LT -> sql.append(column + " < ").value(values.getFirst());
            case LE -> sql.append(column + " <= ").value(values.getFirst());
            case GT -> sql.append(column + " > ").value(values.getFirst());
            case GE -> sql.append(column + " >= ").value(values.getFirst());
            case BETWEEN ->
                sql.append(column + " BETWEEN ")
                        .value(values.get(0))
                        .append(" AND ")
                        .value(values.get(1));
            case IN -> {
                sql.append(column + " IN (");
                for (int i = 0; i < values.size(); i++) {
                    sql.append(i == 0 ? "" : ", ").value(values.get(i));
                }
                yield sql.append(")");
            }
            case CONTAINS -> like(sql, column, "%", values.getFirst(), "%");
            case STARTS_WITH -> like(sql, column, "", values.getFirst(), "%");
            case ENDS_WITH -> like(sql, column, "%", values.getFirst(), "");
            case NOT_CONTAINS ->
                like(sql.append("(NOT "), column, "%", values.getFirst(), "%").append(" OR " + column + " IS NULL)");
        };
    }

    private static Sql like(Sql sql, String column, String before, Object value, String after) {
        String text = ((String) value).replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return sql.append(column + " LIKE ").value(before + text + after).append(" ESCAPE '!'");
    }

    /** 指定した並びの後ろに主キーを足し、同じ値の行の順が変わらないようにする。 */
    String orderByClause(RecordTable table) {
        Map<String, Boolean> keys = new LinkedHashMap<>();
        for (Sort key : sort) {
            table.column(key.column())
                    .filter(column -> column.definition().list().sortable() && isComparable(column))
                    .orElseThrow(() -> ApiException.validation("sort", FieldError.NOT_ALLOWED));
            keys.putIfAbsent(key.column(), !key.descending());
        }
        if (sort.isEmpty()) {
            table.defaultSort().forEach(key -> keys.putIfAbsent(key.column(), !key.descending()));
        }
        table.access().stableOrder().forEach(name -> keys.putIfAbsent(name, true));
        List<String> parts = new ArrayList<>();
        Dialect dialect = table.dialect();
        keys.forEach((name, ascending) -> parts.add(dialect.orderBy(dialect.quote(name), ascending)));
        return parts.isEmpty() ? "" : " ORDER BY " + String.join(", ", parts);
    }
}
