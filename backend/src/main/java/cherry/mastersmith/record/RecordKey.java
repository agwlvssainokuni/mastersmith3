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
import cherry.mastersmith.target.TargetDatabase;
import cherry.mastersmith.target.dialect.Dialect;
import cherry.mastersmith.target.value.ValueParser;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** 1行を指す主キーの値（REC-022）。主キーの列が、過不足なくそろっているものだけを作る。 */
record RecordKey(Map<String, Object> values) {

    /** 後ろを空白で埋める、固定長の文字の型 */
    private static final Set<String> PADDED = Set.of("bpchar", "char", "character", "nchar");

    static RecordKey parse(RecordTable table, Map<String, String> key, List<FieldError> errors) {
        Set<String> names = table.primaryKey().stream().map(RecordColumn::name).collect(Collectors.toSet());
        if (key == null || !key.keySet().equals(names)) {
            errors.add(new FieldError("key", FieldError.INVALID_VALUE));
            return null;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        for (RecordColumn column : table.primaryKey()) {
            ValueParser.Result parsed = ValueParser.parseKey(column.type(), key.get(column.name()));
            if (parsed.value() == null) {
                errors.add(new FieldError(
                        "key." + column.name(), parsed.reason() == null ? FieldError.REQUIRED : parsed.reason()));
            }
            values.put(column.name(), parsed.value());
        }
        return new RecordKey(values);
    }

    /** 書き方の違い（1 と 1.0、固定長の文字の後ろの空白）を除いて、主キーを比べるための形 */
    List<Object> identity(RecordTable table) {
        List<Object> result = new ArrayList<>();
        for (RecordColumn column : table.primaryKey()) {
            Object value = values.get(column.name());
            result.add(
                    switch (value) {
                        case null -> "";
                        case BigDecimal decimal -> decimal.stripTrailingZeros();
                        case String text when PADDED.contains(column.type().baseName()) -> text.stripTrailing();
                        case OffsetDateTime instant -> instant.toInstant();
                        default -> value;
                    });
        }
        return result;
    }

    /** この行だけに当たる条件。かっこで囲んである */
    Sql condition(Dialect dialect) {
        Sql sql = new Sql();
        values.forEach((name, value) -> sql.append(sql.isEmpty() ? "(" : " AND ")
                .append(dialect.quote(name) + " = ")
                .value(value));
        return sql.append(")");
    }

    /** @param lock 読んだ行を、トランザクションの終わりまで排他するか */
    Optional<RecordRow> find(TargetDatabase database, Connection connection, RecordTable table, boolean lock)
            throws SQLException {
        Sql sql = new Sql()
                .append("SELECT " + RecordRow.select(table) + " FROM " + table.sqlName() + " WHERE ")
                .append(condition(table.dialect()))
                .append(lock ? " FOR UPDATE" : "");
        try (PreparedStatement statement = sql.prepare(database, connection);
                ResultSet rs = statement.executeQuery()) {
            return rs.next() ? Optional.of(RecordRow.read(rs, table)) : Optional.empty();
        }
    }
}
