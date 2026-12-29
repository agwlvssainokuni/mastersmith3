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

import cherry.mastersmith.audit.BulkReads;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.target.TargetDatabase;
import cherry.mastersmith.target.TargetErrors;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/** データの表示（REC-001〜005）。 */
@Service
class RecordService {

    private static final int DEFAULT_SIZE = 50;
    private static final Set<Integer> SIZES = Set.of(20, 50, 100, 200);
    private static final int MAX_PAGE = 1_000_000;

    record Page(List<RecordRow> items, int page, int size, long total, String definitionVersion) {}

    private final RecordTables tables;
    private final TargetDatabase database;
    private final BulkReads bulkReads;

    RecordService(RecordTables tables, TargetDatabase database, BulkReads bulkReads) {
        this.tables = tables;
        this.database = database;
        this.bulkReads = bulkReads;
    }

    RecordDefinition definition(long userId, String schema, String table) {
        return RecordDefinition.of(tables.require(userId, schema, table));
    }

    Page search(long userId, String schema, String tableName, RecordQuery query, Integer page, Integer size) {
        RecordTable table = tables.require(userId, schema, tableName);
        int pageNumber = page == null ? 1 : page;
        int pageSize = size == null ? DEFAULT_SIZE : size;
        if (pageNumber < 1 || pageNumber > MAX_PAGE) {
            throw ApiException.validation("page", FieldError.OUT_OF_RANGE);
        }
        if (!SIZES.contains(pageSize)) {
            throw ApiException.validation("size", FieldError.INVALID_VALUE);
        }
        Sql from = from(table, query);
        String order = query.orderByClause(table);
        String version = RecordDefinition.of(table).version();
        long offset = (long) (pageNumber - 1) * pageSize;
        Sql select = new Sql()
                .append("SELECT " + RecordRow.select(table))
                .append(from)
                .append(order + " LIMIT " + pageSize + " OFFSET " + offset);
        Page result;
        try {
            result = database.read(connection -> {
                long total = count(database, connection, from);
                List<RecordRow> items = offset >= total ? List.of() : read(connection, table, select);
                return new Page(items, pageNumber, pageSize, total, version);
            });
        } catch (SQLException e) {
            throw TargetErrors.of(e);
        }
        bulkReads.check(userId, table.name(), result.items().size());
        return result;
    }

    static Sql from(RecordTable table, RecordQuery query) {
        return new Sql().append(" FROM " + table.sqlName()).append(query.whereClause(table));
    }

    static long count(TargetDatabase database, Connection connection, Sql from) throws SQLException {
        try (PreparedStatement statement =
                        new Sql().append("SELECT COUNT(*)").append(from).prepare(database, connection);
                ResultSet rs = statement.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private List<RecordRow> read(Connection connection, RecordTable table, Sql select) throws SQLException {
        try (PreparedStatement statement = select.prepare(database, connection);
                ResultSet rs = statement.executeQuery()) {
            List<RecordRow> rows = new ArrayList<>();
            while (rs.next()) {
                rows.add(RecordRow.read(rs, table).shortened());
            }
            return rows;
        }
    }

    /** 主キーで1行の全文を返す（REC-005）。 */
    RecordRow get(long userId, String schema, String tableName, Map<String, String> key) {
        RecordTable table = tables.require(userId, schema, tableName);
        if (!table.hasKey()) {
            throw ApiException.notFound();
        }
        List<FieldError> errors = new ArrayList<>();
        RecordKey recordKey = RecordKey.parse(table, key, errors);
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        try {
            return database.read(connection ->
                    recordKey.find(database, connection, table, false).orElseThrow(ApiException::notFound));
        } catch (SQLException e) {
            throw TargetErrors.of(e);
        }
    }
}
