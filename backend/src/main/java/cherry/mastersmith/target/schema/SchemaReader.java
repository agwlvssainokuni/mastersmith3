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
package cherry.mastersmith.target.schema;

import cherry.mastersmith.target.Deadline;
import cherry.mastersmith.target.TargetDatabase;
import cherry.mastersmith.target.TargetErrors;
import cherry.mastersmith.target.dialect.Dialect;
import cherry.mastersmith.target.schema.TargetSchema.TargetColumn;
import cherry.mastersmith.target.schema.TargetSchema.TargetForeignKey;
import cherry.mastersmith.target.schema.TargetSchema.TargetTable;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** 対象DB の構造を読む。設定のスキーマ1つだけを読む。 */
@Component
public class SchemaReader {

    private static final Set<String> INTEGERS = Set.of("tinyint", "smallint", "mediumint", "int", "integer", "bigint");
    private static final Pattern UNSIGNED = Pattern.compile("\\bunsigned\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TINYINT_1 = Pattern.compile("tinyint\\(1\\)(\\s.*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern TEMPORAL = Pattern.compile("(time|datetime|timestamp).*", Pattern.CASE_INSENSITIVE);

    private final TargetDatabase database;

    SchemaReader(TargetDatabase database) {
        this.database = database;
    }

    /** @throws cherry.mastersmith.common.error.ApiException 設定が無いか、読めないとき */
    public TargetSchema read() {
        String schema = database.schema();
        try {
            return database.read(connection -> new Reading(connection, schema).read());
        } catch (SQLException e) {
            throw TargetErrors.of(e);
        }
    }

    @FunctionalInterface
    private interface RowHandler {
        void accept(ResultSet rs) throws SQLException;
    }

    private final class Reading {

        private final Connection connection;
        private final String schema;
        private final Dialect dialect = database.dialect();

        private Reading(Connection connection, String schema) {
            this.connection = connection;
            this.schema = schema;
        }

        private void each(String sql, RowHandler handler) throws SQLException {
            try (PreparedStatement statement = database.prepare(connection, sql)) {
                statement.setString(1, schema);
                Deadline deadline = Deadline.after(database.statementTimeout());
                try (ResultSet rs = statement.executeQuery()) {
                    while (rs.next()) {
                        deadline.check();
                        handler.accept(rs);
                    }
                }
            }
        }

        private TargetSchema read() throws SQLException {
            Map<String, List<TargetColumn>> columns = new HashMap<>();
            each(
                    dialect.columnsSql(),
                    rs -> columns.computeIfAbsent(rs.getString(1), _ -> new ArrayList<>())
                            .add(column(rs)));
            Map<String, List<String>> primaryKeys = new HashMap<>();
            each(
                    dialect.primaryKeysSql(),
                    rs -> primaryKeys
                            .computeIfAbsent(rs.getString(1), _ -> new ArrayList<>())
                            .add(rs.getString(3)));
            Map<String, Map<String, TargetForeignKey>> foreignKeys = new HashMap<>();
            each(dialect.foreignKeysSql(), rs -> {
                String referenced = rs.getString(4);
                TargetForeignKey key = foreignKeys
                        .computeIfAbsent(rs.getString(1), _ -> new LinkedHashMap<>())
                        .computeIfAbsent(
                                rs.getString(2),
                                _ -> new TargetForeignKey(new ArrayList<>(), referenced, new ArrayList<>()));
                key.columns().add(rs.getString(3));
                key.referencedColumns().add(rs.getString(5));
            });
            List<TargetTable> tables = new ArrayList<>();
            each(dialect.tablesSql(), rs -> {
                String name = rs.getString(1);
                if (columns.containsKey(name)) {
                    tables.add(new TargetTable(
                            name,
                            rs.getInt(2) == 1,
                            rs.getString(3),
                            List.copyOf(columns.get(name)),
                            List.copyOf(primaryKeys.getOrDefault(name, List.of())),
                            List.copyOf(foreignKeys.getOrDefault(name, Map.of()).values())));
                }
            });
            // DB の照合順序によらず、いつも同じ順にする
            tables.sort(Comparator.comparing((TargetTable table) -> table.name().toLowerCase(Locale.ROOT))
                    .thenComparing(TargetTable::name));
            return new TargetSchema(schema, List.copyOf(tables));
        }

        private TargetColumn column(ResultSet rs) throws SQLException {
            String type = rs.getString(3);
            String fullType = rs.getString(10) == null ? "" : rs.getString(10).strip();
            if (INTEGERS.contains(type.toLowerCase(Locale.ROOT))
                    && UNSIGNED.matcher(fullType).find()) {
                type = type + " unsigned";
            }
            Integer precision = integer(rs, 5);
            if (type.equalsIgnoreCase("date") || type.toLowerCase(Locale.ROOT).startsWith("interval")) {
                precision = null;
            }
            boolean usual = TEMPORAL.matcher(type).matches()
                    && Integer.valueOf(dialect.defaultFractionDigits()).equals(precision);
            return new TargetColumn(
                    rs.getString(2),
                    type,
                    integer(rs, 4),
                    precision,
                    usual,
                    integer(rs, 6),
                    rs.getInt(7) == 1,
                    rs.getInt(8) == 1,
                    TINYINT_1.matcher(fullType).matches(),
                    rs.getString(9));
        }

        /** 整数に収まらない数（{@code longtext} の長さなど）は、無いものとする。 */
        private static Integer integer(ResultSet rs, int index) throws SQLException {
            long value = rs.getLong(index);
            return rs.wasNull() || value > Integer.MAX_VALUE ? null : (int) value;
        }
    }
}
