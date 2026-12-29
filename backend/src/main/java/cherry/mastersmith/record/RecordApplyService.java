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
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.record.RecordChanges.Change;
import cherry.mastersmith.record.RecordChanges.Checked;
import cherry.mastersmith.record.RecordChanges.Operation;
import cherry.mastersmith.record.RecordChanges.Prepared;
import cherry.mastersmith.record.RecordChanges.RowError;
import cherry.mastersmith.target.TargetDatabase;
import cherry.mastersmith.target.TargetErrors;
import cherry.mastersmith.target.dialect.Dialect;
import cherry.mastersmith.target.dialect.WriteFailure;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

/** 未反映の変更をまとめて反映する（REC-022〜024）。1件でも失敗したら、全部を取り消す。 */
@Service
class RecordApplyService {

    record ApplyRequest(String schema, String table, String definitionVersion, List<Change> changes) {}

    record Applied(int created, int updated, int deleted) {}

    /** 監査の1件に入れる行の数。詳細の長さの上限を超えないように分ける */
    private static final int AUDIT_ROWS = 1_000;

    /** 1件に入れる長さ。列の多いテーブルでは、行の数より先にこちらで分ける */
    private static final int AUDIT_LENGTH = 900_000;

    private final RecordTables tables;
    private final TargetDatabase database;
    private final AuditService audit;
    private final AppProperties properties;
    private final MeterRegistry meters;
    private final ObjectMapper objectMapper;

    RecordApplyService(
            RecordTables tables,
            TargetDatabase database,
            AuditService audit,
            AppProperties properties,
            MeterRegistry meters,
            ObjectMapper objectMapper) {
        this.tables = tables;
        this.database = database;
        this.audit = audit;
        this.properties = properties;
        this.meters = meters;
        this.objectMapper = objectMapper;
    }

    Applied apply(long userId, ApplyRequest request) {
        RecordTable table = tables.require(userId, request.schema(), request.table());
        AuditEntry entry = AuditEntry.of(AuditType.RECORDS_APPLIED, userId)
                .target(table.name())
                .with("role", table.roleName());
        int requested = request.changes() == null ? 0 : request.changes().size();
        List<Prepared> changes = List.of();
        try {
            if (!RecordDefinition.of(table).version().equals(request.definitionVersion())) {
                throw new ApiException(ErrorCode.REVISION_CHANGED);
            }
            changes = check(table, request.changes());
            write(table, changes);
        } catch (ApiException e) {
            if (e.code() == ErrorCode.RESULT_UNKNOWN) {
                // 保存されたかもしれないので、後で確かめられるように、行も残す
                record(entry, changes, part -> audit.failure(part, e.code().name()));
            } else {
                audit.failure(entry.with("changes", requested), e.code().name());
            }
            throw e;
        }
        record(entry, changes, audit::success);
        for (Operation operation : Operation.values()) {
            meters.counter("ms.records.applied", "operation", operation.name()).increment(count(changes, operation));
        }
        return new Applied(
                count(changes, Operation.CREATE), count(changes, Operation.UPDATE), count(changes, Operation.DELETE));
    }

    private static int count(List<Prepared> changes, Operation operation) {
        return (int) changes.stream()
                .filter(change -> change.operation() == operation)
                .count();
    }

    /** 対象DB に書く前の検証。誤りは、参照先と照らすものまで、まとめて返す。 */
    private List<Prepared> check(RecordTable table, List<Change> changes) {
        if (changes == null || changes.isEmpty()) {
            throw ApiException.validation("changes", FieldError.REQUIRED);
        }
        if (changes.size() > properties.records().maxChanges()) {
            throw ApiException.validation("changes", FieldError.OUT_OF_RANGE);
        }
        Checked checked = RecordChanges.check(table, changes);
        List<RowError> errors = new ArrayList<>(checked.errors());
        ReferenceChecks references = new ReferenceChecks(database, table);
        if (references.needed(checked.changes())) {
            try {
                errors.addAll(database.read(connection -> references.references(connection, checked.changes())));
            } catch (SQLException e) {
                throw TargetErrors.of(e);
            }
        }
        if (!errors.isEmpty()) {
            throw RecordChanges.invalid(errors);
        }
        return checked.changes();
    }

    // ---- 監査

    private void record(AuditEntry entry, List<Prepared> changes, Consumer<AuditEntry> save) {
        List<List<Map<String, Object>>> parts = new ArrayList<>();
        int length = 0;
        for (Prepared change : changes) {
            Map<String, Object> row = describe(change);
            int added = objectMapper.writeValueAsString(row).length() + 1;
            if (parts.isEmpty() || parts.getLast().size() >= AUDIT_ROWS || length + added > AUDIT_LENGTH) {
                parts.add(new ArrayList<>());
                length = 0;
            }
            parts.getLast().add(row);
            length += added;
        }
        for (int i = 0; i < parts.size(); i++) {
            save.accept(entry.with("created", count(changes, Operation.CREATE))
                    .with("updated", count(changes, Operation.UPDATE))
                    .with("deleted", count(changes, Operation.DELETE))
                    .with("part", parts.size() == 1 ? null : (i + 1) + "/" + parts.size())
                    .with("rows", parts.get(i)));
        }
    }

    /** 監査に残すのは、操作・主キー・列の名前だけ。値は残さない。 */
    private static Map<String, Object> describe(Prepared change) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("operation", change.operation());
        Map<String, String> key = new LinkedHashMap<>();
        change.keyForAudit().forEach((name, value) -> key.put(name, String.valueOf(value)));
        result.put("key", key);
        if (change.operation() != Operation.DELETE) {
            result.put("columns", List.copyOf(change.values().keySet()));
        }
        return result;
    }

    // ---- 書く

    private void write(RecordTable table, List<Prepared> changes) {
        try {
            database.write(connection -> {
                verify(connection, table, changes);
                changes.stream()
                        .sorted(Comparator.comparing(Prepared::operation))
                        .forEachOrdered(change -> writeOne(connection, table, change));
                List<RowError> duplicates = new ReferenceChecks(database, table).duplicates(connection, changes);
                if (!duplicates.isEmpty()) {
                    throw RecordChanges.invalid(duplicates);
                }
                commit(connection, table);
                return null;
            });
        } catch (SQLException e) {
            throw TargetErrors.of(e);
        }
    }

    /** 変更と削除の行を排他して読み直し、画面で読んだときのままかを確かめる（REC-024）。 */
    private void verify(Connection connection, RecordTable table, List<Prepared> changes) throws SQLException {
        List<RowError> errors = new ArrayList<>();
        // いつも同じ順で排他し、互いに待ち合って止まるのを防ぐ
        List<Prepared> existing = changes.stream()
                .filter(change -> change.operation() != Operation.CREATE)
                .sorted(Comparator.comparing(change -> change.key().values().toString()))
                .toList();
        for (Prepared change : existing) {
            Optional<RecordRow> current = lock(connection, table, change);
            if (current.isEmpty()) {
                errors.add(RowError.of(change.index(), null, "ROW_NOT_FOUND"));
            } else if (!current.get().rowVersion().equals(change.rowVersion())) {
                errors.add(new RowError(change.index(), null, "ROW_CHANGED", current.get()));
            }
        }
        if (!errors.isEmpty()) {
            errors.sort(Comparator.comparing(RowError::index));
            throw rejected(errors);
        }
    }

    private Optional<RecordRow> lock(Connection connection, RecordTable table, Prepared change) throws SQLException {
        try {
            return change.key().find(database, connection, table, true);
        } catch (SQLException e) {
            // 書き込みの権限が無ければ、書く前の排他で断られる
            if (table.dialect()
                    .classifyWriteFailure(e)
                    .filter(WriteFailure.DENIED_BY_DATABASE::equals)
                    .isPresent()) {
                throw rejected(List.of(RowError.of(change.index(), null, WriteFailure.DENIED_BY_DATABASE.name())));
            }
            throw e;
        }
    }

    private static ApiException rejected(List<RowError> errors) {
        return new ApiException(ErrorCode.CHANGES_REJECTED, List.of(), Map.of("rowErrors", errors), null);
    }

    private void writeOne(Connection connection, RecordTable table, Prepared change) {
        try {
            int affected = switch (change.operation()) {
                case CREATE -> insert(connection, table, change);
                case UPDATE -> update(connection, table, change);
                case DELETE -> delete(connection, table, change);
            };
            if (affected != 1) {
                // トリガーなどで、思ったとおりに書けなかった
                throw rejected(List.of(RowError.of(change.index(), null, "ROW_NOT_FOUND")));
            }
        } catch (SQLException e) {
            WriteFailure failure = table.dialect()
                    .classifyWriteFailure(e)
                    .map(found -> direction(found, table, change.operation(), e))
                    .orElseThrow(() -> TargetErrors.of(e));
            throw rejected(List.of(RowError.of(change.index(), columnOf(table, change, failure, e), failure.name())));
        }
    }

    /** 参照のどちらの側の問題か。対象DB の文言は、設定された言語によって変わるため、操作と制約の持ち主で決める。 */
    private static WriteFailure direction(
            WriteFailure failure, RecordTable table, Operation operation, SQLException e) {
        if (failure != WriteFailure.REFERENCED && failure != WriteFailure.REFERENCE_NOT_FOUND) {
            return failure;
        }
        return switch (operation) {
            case CREATE -> WriteFailure.REFERENCE_NOT_FOUND;
            case DELETE -> WriteFailure.REFERENCED;
            case UPDATE ->
                table.dialect()
                        .violatedTable(e)
                        .map(owner -> owner.equals(table.access().name())
                                ? WriteFailure.REFERENCE_NOT_FOUND
                                : WriteFailure.REFERENCED)
                        .orElse(failure);
        };
    }

    /**
     * 確定する。確かめを確定のときまで遅らせる制約（DEFERRABLE）は、ここで初めて断られる。どの行かは分からない。
     *
     * <p>途中で通信が切れたら、保存できたかは分からない。もう一度送ると、二重に作ることがある。
     */
    private static void commit(Connection connection, RecordTable table) {
        try {
            connection.commit();
        } catch (SQLException e) {
            WriteFailure failure = table.dialect().classifyWriteFailure(e).orElse(null);
            if (failure != null) {
                throw rejected(List.of(new RowError(null, null, failure.name(), null)));
            }
            // 40 は、対象DB が取り消したことを表す
            if (e.getSQLState() != null && e.getSQLState().startsWith("40")) {
                throw TargetErrors.of(e);
            }
            throw new ApiException(ErrorCode.RESULT_UNKNOWN, e);
        }
    }

    private int execute(Connection connection, Sql sql) throws SQLException {
        try (PreparedStatement statement = sql.prepare(database, connection)) {
            return statement.executeUpdate();
        }
    }

    private int delete(Connection connection, RecordTable table, Prepared change) throws SQLException {
        return execute(
                connection,
                new Sql()
                        .append("DELETE FROM " + table.sqlName() + " WHERE ")
                        .append(change.key().condition(table.dialect())));
    }

    private int update(Connection connection, RecordTable table, Prepared change) throws SQLException {
        Sql sql = new Sql().append("UPDATE " + table.sqlName() + " SET ");
        String separator = "";
        for (var entry : change.values().entrySet()) {
            sql.append(separator + table.dialect().quote(entry.getKey()) + " = ")
                    .value(entry.getValue());
            separator = ", ";
        }
        return execute(connection, sql.append(" WHERE ").append(change.key().condition(table.dialect())));
    }

    private int insert(Connection connection, RecordTable table, Prepared change) throws SQLException {
        Dialect dialect = table.dialect();
        Sql names = new Sql();
        Sql values = new Sql();
        change.values().forEach((name, value) -> {
            String separator = names.isEmpty() ? "" : ", ";
            names.append(separator + dialect.quote(name));
            values.append(separator).value(value);
        });
        Sql sql = new Sql().append("INSERT INTO " + table.sqlName());
        if (names.isEmpty()) {
            sql.append(dialect.emptyInsert());
        } else {
            sql.append(" (").append(names).append(") VALUES (").append(values).append(")");
        }
        // 監査に残すために、対象DB が決めた主キーの値を受け取る。読めない主キーは、求めても断られることがある
        List<String> generated = !table.hasKey()
                ? List.of()
                : table.primaryKey().stream()
                        .map(RecordColumn::name)
                        .filter(name -> !change.generated().containsKey(name))
                        .toList();
        if (generated.isEmpty()) {
            return execute(connection, sql);
        }
        try (PreparedStatement statement = sql.prepare(database, connection, generated)) {
            int affected = statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    int count = Math.min(generated.size(), keys.getMetaData().getColumnCount());
                    for (int i = 0; i < count; i++) {
                        change.generated().put(generated.get(i), keys.getString(i + 1));
                    }
                }
            }
            return affected;
        }
    }

    /**
     * どの列の問題か。対象DB の文言に、書いた列の名前があるかで決める。文言そのものは外に出さない。
     *
     * @return 1つに決まらなければ null
     */
    private static String columnOf(RecordTable table, Prepared change, WriteFailure failure, SQLException e) {
        if (failure == WriteFailure.REFERENCED || failure == WriteFailure.DENIED_BY_DATABASE) {
            return null;
        }
        Set<String> written = change.values().keySet();
        if (change.operation() == Operation.UPDATE && written.size() == 1) {
            return written.iterator().next();
        }
        String message = table.dialect().errorMessage(e);
        List<String> exact = mentioned(written, message, "[\\p{L}\\p{N}_]");
        // 「uq_表_列」のような、制約の名前の一部としても探す
        List<String> found = exact.isEmpty() ? mentioned(written, message, "[\\p{L}\\p{N}]") : exact;
        return found.size() == 1 ? found.getFirst() : null;
    }

    /** @param letter 名前の前後にあれば、別の名前の一部とみなす文字 */
    private static List<String> mentioned(Set<String> names, String message, String letter) {
        return names.stream()
                .filter(name -> Pattern.compile(
                                "(?<!" + letter + ")" + Pattern.quote(name) + "(?!" + letter + ")",
                                Pattern.CASE_INSENSITIVE)
                        .matcher(message)
                        .find())
                .toList();
    }
}
