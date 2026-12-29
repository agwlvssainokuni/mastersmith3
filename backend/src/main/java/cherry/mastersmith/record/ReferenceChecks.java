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

import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.record.RecordChanges.Operation;
import cherry.mastersmith.record.RecordChanges.Prepared;
import cherry.mastersmith.record.RecordChanges.RowError;
import cherry.mastersmith.target.TargetDatabase;
import cherry.mastersmith.target.dialect.Dialect;
import cherry.mastersmith.target.dialect.WriteFailure;
import cherry.mastersmith.target.value.ValueParser;
import cherry.mastersmith.target.value.ValueReader;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** 対象DB と照らす検証（REC-022 の 5・6）。外部キーや一意の制約が無くても、DSL の決まりとして確かめる。 */
final class ReferenceChecks {

    private static final int CHUNK = 500;

    private final TargetDatabase database;
    private final RecordTable table;

    ReferenceChecks(TargetDatabase database, RecordTable table) {
        this.database = database;
        this.table = table;
    }

    /** 参照先と照らす値があるか。無ければ、対象DB につながない */
    boolean needed(List<Prepared> changes) {
        return table.columns().stream()
                .anyMatch(column ->
                        column.reference() != null && !valuesOf(column, changes).isEmpty());
    }

    /** 参照の列に入れる値が、参照先にあるか。変えていない列は確かめない。 */
    List<RowError> references(Connection connection, List<Prepared> changes) throws SQLException {
        List<RowError> errors = new ArrayList<>();
        for (RecordColumn column : table.columns()) {
            if (column.reference() != null) {
                Map<Object, List<Integer>> wanted = valuesOf(column, changes);
                remove(wanted, addedTogether(column.reference(), changes));
                for (Object missing : missing(connection, column.reference(), new ArrayList<>(wanted.keySet()))) {
                    wanted.get(missing)
                            .forEach(index -> errors.add(
                                    RowError.of(index, column.name(), WriteFailure.REFERENCE_NOT_FOUND.name())));
                }
            }
        }
        return errors;
    }

    /** 値ごとの、その値を入れる変更の番号 */
    private static Map<Object, List<Integer>> valuesOf(RecordColumn column, List<Prepared> changes) {
        Map<Object, List<Integer>> result = new LinkedHashMap<>();
        for (Prepared change : changes) {
            Object value = change.values().get(column.name());
            if (value != null && !value.equals("")) {
                result.computeIfAbsent(value, _ -> new ArrayList<>()).add(change.index());
            }
        }
        return result;
    }

    private static void remove(Map<Object, List<Integer>> wanted, List<Object> found) {
        wanted.keySet().removeIf(value -> found.stream().anyMatch(other -> same(other, value)));
    }

    private static boolean same(Object a, Object b) {
        return a.getClass() == b.getClass() && ValueParser.same(a, b);
    }

    /** 自分のテーブルを参照する列では、一緒に入れる値も参照先になる。 */
    private List<Object> addedTogether(Reference reference, List<Prepared> changes) {
        if (!reference.table().name().equals(table.access().name())) {
            return List.of();
        }
        return changes.stream()
                .filter(change -> change.operation() != Operation.DELETE)
                .flatMap(change ->
                        Stream.ofNullable(change.values().get(reference.value().name())))
                .toList();
    }

    private List<Object> missing(Connection connection, Reference reference, List<Object> values) throws SQLException {
        List<Object> missing = new ArrayList<>();
        for (int from = 0; from < values.size(); from += CHUNK) {
            List<Object> chunk = values.subList(from, Math.min(from + CHUNK, values.size()));
            List<Object> found = find(connection, reference, chunk);
            for (Object value : chunk) {
                // 照合順序や末尾の空白の扱いは DB によるので、同じ形で見つからなければ、1つずつ DB に聞く
                if (found.stream().noneMatch(other -> same(other, value))
                        && find(connection, reference, List.of(value)).isEmpty()) {
                    missing.add(value);
                }
            }
        }
        return missing;
    }

    private List<Object> find(Connection connection, Reference reference, List<Object> values) throws SQLException {
        Dialect dialect = table.dialect();
        String column = dialect.quote(reference.value().name());
        Sql sql = new Sql()
                .append("SELECT DISTINCT " + column + " FROM "
                        + dialect.qualified(
                                reference.table().schema(), reference.table().name()) + " WHERE " + column + " IN (");
        for (int i = 0; i < values.size(); i++) {
            sql.append(i == 0 ? "" : ", ").value(values.get(i));
        }
        List<Object> found = new ArrayList<>();
        try (PreparedStatement statement = sql.append(")").prepare(database, connection);
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                String text = ValueReader.read(
                        dialect, rs, 1, reference.value().type().valueType());
                Object value = ValueParser.parse(reference.value().type(), text).value();
                // 読めない値でも、見つかったことは残す
                found.add(value == null ? text : value);
            }
        }
        return found;
    }

    /** DSL で一意の列の値が、書いた後のテーブルで重なっていないか。書いた後、確定する前に呼ぶ。 */
    List<RowError> duplicates(Connection connection, List<Prepared> changes) throws SQLException {
        List<RowError> errors = new ArrayList<>();
        for (RecordColumn column : table.columns()) {
            if (column.unique()) {
                for (var entry : valuesOf(column, changes).entrySet()) {
                    Sql from = new Sql()
                            .append(" FROM " + table.sqlName() + " WHERE "
                                    + table.dialect().quote(column.name()) + " = ")
                            .value(entry.getKey());
                    if (RecordService.count(database, connection, from) > 1) {
                        entry.getValue()
                                .forEach(index -> errors.add(RowError.of(index, column.name(), FieldError.DUPLICATE)));
                    }
                }
            }
        }
        return errors;
    }
}
