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
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.dsl.DslModel.OptionItem;
import cherry.mastersmith.dsl.DslModel.ValidationType;
import cherry.mastersmith.role.Denial;
import cherry.mastersmith.target.ValueType;
import cherry.mastersmith.target.value.ValueParser;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 反映する変更を、対象DB に書く前にすべて確かめる（REC-022 の 2〜4）。 */
final class RecordChanges {

    /** 並べた順に行う。先に消して、一意制約の値を空ける */
    enum Operation {
        DELETE,
        UPDATE,
        CREATE
    }

    /** @param values 変える列だけの値。作るときは、書いていない列に DB の既定値が入る */
    record Change(Operation operation, Map<String, String> key, String rowVersion, Map<String, String> values) {}

    /**
     * 行の誤り。
     *
     * @param index 変更の番号（0 から）。どの行か分からなければ null
     * @param column 列の名前。行の全体の問題なら null
     * @param current ほかの人が変えていたときの、今の行
     */
    record RowError(Integer index, String column, String reason, RecordRow current) {

        static RowError of(int index, String column, String reason) {
            return new RowError(index, column, reason, null);
        }
    }

    /**
     * 確かめた変更。
     *
     * @param values Java の値。NULL は null。誤りのあった列は入れない
     * @param generated 作った行の主キー。採番された値は、書いた後に入れる
     */
    record Prepared(
            int index,
            Operation operation,
            RecordKey key,
            String rowVersion,
            Map<String, Object> values,
            Map<String, Object> generated) {

        Map<String, Object> keyForAudit() {
            return key != null ? key.values() : generated;
        }
    }

    /** 確かめた結果。誤りがあるときの changes は、書くのに使ってはならない */
    record Checked(List<Prepared> changes, List<RowError> errors) {}

    private final RecordTable table;
    private final PatternMatcher patterns = new PatternMatcher();
    private final List<RowError> errors = new ArrayList<>();

    private RecordChanges(RecordTable table) {
        this.table = table;
    }

    static ApiException invalid(List<RowError> errors) {
        List<RowError> sorted = errors.stream()
                .sorted(Comparator.comparing(RowError::index, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
        return new ApiException(ErrorCode.VALIDATION_FAILED, List.of(), Map.of("rowErrors", sorted), null);
    }

    static Checked check(RecordTable table, List<Change> changes) {
        RecordChanges checker = new RecordChanges(table);
        List<Prepared> result = new ArrayList<>();
        Set<List<Object>> keys = new HashSet<>();
        for (int i = 0; i < changes.size(); i++) {
            Change change = changes.get(i);
            if (change == null || change.operation() == null) {
                checker.error(i, null, FieldError.INVALID_VALUE);
                continue;
            }
            Prepared prepared = checker.prepare(i, change);
            if (prepared.key() != null && !keys.add(prepared.key().identity(table))) {
                checker.error(i, null, FieldError.DUPLICATE);
            }
            result.add(prepared);
        }
        return new Checked(result, List.copyOf(checker.errors));
    }

    private void error(int index, String column, String reason) {
        errors.add(RowError.of(index, column, reason));
    }

    private Prepared prepare(int index, Change change) {
        Denial denial = switch (change.operation()) {
            case CREATE -> table.access().create();
            case UPDATE -> table.access().update();
            case DELETE -> table.access().delete();
        };
        if (denial != null) {
            // できない操作の中身までは調べない
            error(index, null, denial.name());
            return new Prepared(index, change.operation(), null, null, Map.of(), Map.of());
        }
        RecordKey key = change.operation() == Operation.CREATE ? null : key(index, change);
        Map<String, Object> values = change.operation() == Operation.DELETE ? Map.of() : values(index, change);
        Map<String, Object> generated = new LinkedHashMap<>();
        if (change.operation() == Operation.CREATE) {
            checkRequired(index, change);
            table.access().definition().primaryKey().stream()
                    .filter(name -> values.get(name) != null)
                    .forEach(name -> generated.put(name, values.get(name)));
        } else if (change.operation() == Operation.UPDATE
                && (change.values() == null || change.values().isEmpty())) {
            error(index, null, FieldError.REQUIRED);
        }
        return new Prepared(index, change.operation(), key, change.rowVersion(), values, generated);
    }

    private RecordKey key(int index, Change change) {
        List<FieldError> keyErrors = new ArrayList<>();
        RecordKey key = RecordKey.parse(table, change.key(), keyErrors);
        keyErrors.forEach(e -> error(index, null, e.reason()));
        if (change.rowVersion() == null) {
            error(index, null, FieldError.REQUIRED);
        }
        return keyErrors.isEmpty() ? key : null;
    }

    private Map<String, Object> values(int index, Change change) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, String> texts = change.values() == null ? Map.of() : change.values();
        texts.forEach((name, text) -> {
            RecordColumn column = table.column(name).orElse(null);
            if (column == null) {
                // 見えない列の名前は、送られてきたものでも返さない
                error(index, null, FieldError.NOT_ALLOWED);
                return;
            }
            Denial denial = change.operation() == Operation.CREATE ? column.create() : column.update();
            if (denial != null) {
                error(index, name, denial.name());
                return;
            }
            ValueParser.Result parsed = ValueParser.parse(column.type(), text);
            String reason = parsed.isValid() ? checkValue(column, parsed.value()) : parsed.reason();
            if (reason != null) {
                error(index, name, reason);
            } else {
                result.put(name, parsed.value());
            }
        });
        return result;
    }

    /** 作る行で書いていない列。DSL で必須の列には、対象DB の既定値も採番も無い。 */
    private void checkRequired(int index, Change change) {
        for (RecordColumn column : table.columns()) {
            boolean written = change.values() != null && change.values().containsKey(column.name());
            if (!written && column.required() && column.create() == null) {
                error(index, column.name(), FieldError.REQUIRED);
            }
        }
    }

    /** @return 値が DSL の決まりに合わない理由。合えば null */
    private String checkValue(RecordColumn column, Object value) {
        if (value == null || value.equals("")) {
            if (column.required()) {
                return FieldError.REQUIRED;
            }
            return value == null && !column.nullable() ? FieldError.NOT_NULL : null;
        }
        String reason = switch (value) {
            case String text -> checkText(column, text);
            case BigInteger number -> checkNumber(column, new BigDecimal(number));
            case BigDecimal number -> checkNumber(column, number);
            default -> null;
        };
        return reason != null ? reason : checkChoice(column, value);
    }

    private String checkText(RecordColumn column, String text) {
        int length = text.codePointCount(0, text.length());
        Integer max = column.maxLength();
        if (max != null && length > max) {
            return FieldError.TOO_LONG;
        }
        BigDecimal min = column.number(ValidationType.MIN_LENGTH);
        if (min != null && BigDecimal.valueOf(length).compareTo(min) < 0) {
            return FieldError.TOO_SHORT;
        }
        return column.definition()
                .validation(ValidationType.PATTERN)
                .map(rule -> patterns.check(rule.value().toString(), text))
                .orElse(null);
    }

    private static String checkNumber(RecordColumn column, BigDecimal number) {
        BigDecimal min = column.number(ValidationType.MIN);
        BigDecimal max = column.number(ValidationType.MAX);
        boolean outside = (min != null && number.compareTo(min) < 0) || (max != null && number.compareTo(max) > 0);
        return outside ? FieldError.OUT_OF_RANGE : null;
    }

    private static String checkChoice(RecordColumn column, Object value) {
        List<OptionItem> choices = column.choices();
        if (choices.isEmpty() || column.valueType() == ValueType.BOOLEAN) {
            return null;
        }
        boolean found = choices.stream()
                .map(item -> ValueParser.parse(column.type(), item.value()).value())
                .anyMatch(item -> item != null && ValueParser.same(item, value));
        return found ? null : FieldError.NOT_A_CHOICE;
    }
}
