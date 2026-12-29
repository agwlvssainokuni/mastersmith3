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

import cherry.mastersmith.audit.AuditEntry;
import cherry.mastersmith.audit.AuditService;
import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.common.csv.CsvWriter;
import cherry.mastersmith.common.csv.Spool;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.target.Deadline;
import cherry.mastersmith.target.TargetDatabase;
import cherry.mastersmith.target.TargetErrors;
import cherry.mastersmith.target.ValueType;
import cherry.mastersmith.target.value.ValueReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/** 絞り込んだ全件を CSV にする（REC-040）。 */
@Service
class RecordExportService {

    /** @param guardFormulas 数式として動く文字の先頭に {@code '} を付けるか。省くと付けない */
    record ExportRequest(
            String schema,
            String table,
            List<RecordQuery.Condition> conditions,
            List<RecordQuery.Sort> sort,
            Boolean guardFormulas) {}

    private final RecordTables tables;
    private final TargetDatabase database;
    private final AuditService audit;
    private final int maxRows;

    RecordExportService(RecordTables tables, TargetDatabase database, AuditService audit, AppProperties properties) {
        this.tables = tables;
        this.database = database;
        this.audit = audit;
        this.maxRows = properties.csv().maxExportRows();
    }

    /** すべて書き終えたものを返す。閉じるのは呼び出し元 */
    Spool export(long userId, ExportRequest request) throws IOException {
        RecordTable table = tables.require(userId, request.schema(), request.table());
        AuditEntry entry = AuditEntry.of(AuditType.RECORDS_EXPORTED, userId)
                .target(table.name())
                .with("role", table.roleName());
        Spool spool = new Spool();
        boolean done = false;
        try {
            RecordQuery query = new RecordQuery(request.conditions(), request.sort());
            long rows = export(table, query, Boolean.TRUE.equals(request.guardFormulas()), spool);
            audit.success(entry.with("rows", rows));
            done = true;
            return spool;
        } catch (ApiException e) {
            audit.failure(entry, e.code().name());
            throw e;
        } finally {
            if (!done) {
                spool.close();
            }
        }
    }

    private long export(RecordTable table, RecordQuery query, boolean guard, Spool spool) {
        Sql from = RecordService.from(table, query);
        String order = query.orderByClause(table);
        try {
            return database.read(connection -> {
                requireWithin(RecordService.count(database, connection, from));
                try {
                    return write(connection, table, from, order, guard, spool);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (SQLException e) {
            throw TargetErrors.of(e);
        }
    }

    private void requireWithin(long count) {
        if (count > maxRows) {
            throw tooMany("TOO_MANY_ROWS", count, maxRows);
        }
    }

    static ApiException tooMany(String reason, long count, int max) {
        return new ApiException(
                ErrorCode.CONFLICT, List.of(), Map.of("reason", reason, "count", count, "max", max), null);
    }

    private long write(Connection connection, RecordTable table, Sql from, String order, boolean guard, Spool spool)
            throws SQLException, IOException {
        List<RecordColumn> columns = table.exported();
        CsvWriter csv = new CsvWriter(spool.output());
        csv.row(columns.stream().map(RecordColumn::name).toList());
        // 書く列が1つも無くても、文の形は保つ
        String select = columns.isEmpty()
                ? "1"
                : columns.stream()
                        .map(column -> ValueReader.expression(table.dialect(), column.name(), column.valueType()))
                        .collect(Collectors.joining(", "));
        Sql sql = new Sql().append("SELECT " + select).append(from).append(order);
        long rows = 0;
        try (PreparedStatement statement = sql.prepare(database, connection)) {
            statement.setFetchSize(table.dialect().streamingFetchSize());
            Deadline deadline = Deadline.after(database.statementTimeout());
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    deadline.check();
                    // 数えた後に行が増えていることがある
                    requireWithin(++rows);
                    csv.row(row(rs, table, columns, guard));
                }
            }
        }
        csv.flush();
        return rows;
    }

    private static List<String> row(ResultSet rs, RecordTable table, List<RecordColumn> columns, boolean guard)
            throws SQLException {
        List<String> values = new ArrayList<>(columns.size());
        for (int i = 0; i < columns.size(); i++) {
            ValueType type = columns.get(i).valueType();
            String value = ValueReader.read(table.dialect(), rs, i + 1, type);
            // 負の数にまで付けると、数として扱えなくなる
            boolean text = type == ValueType.STRING || type == ValueType.OTHER;
            values.add(guard && text ? CsvWriter.guardFormula(value) : value);
        }
        return values;
    }
}
