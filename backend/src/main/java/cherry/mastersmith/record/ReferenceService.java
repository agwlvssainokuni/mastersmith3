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
import cherry.mastersmith.dsl.DslModel.Label;
import cherry.mastersmith.dsl.DslModel.OptionSource;
import cherry.mastersmith.record.RecordQuery.Condition;
import cherry.mastersmith.record.RecordQuery.Operator;
import cherry.mastersmith.record.Reference.SearchField;
import cherry.mastersmith.role.ColumnAccess;
import cherry.mastersmith.target.TargetDatabase;
import cherry.mastersmith.target.TargetErrors;
import cherry.mastersmith.target.ValueType;
import cherry.mastersmith.target.dialect.Dialect;
import cherry.mastersmith.target.value.ValueParser;
import cherry.mastersmith.target.value.ValueReader;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** 参照先の値と見出し（REC-030〜033）。参照先のテーブルと列は DSL から決め、要求では受け取らない。 */
@Service
class ReferenceService {

    record Option(String value, String label) {}

    /** @param tooMany 選択肢が多すぎて、検索して選ぶ形にするか。そのとき items は空 */
    record Options(boolean tooMany, List<Option> items) {}

    /** 絞り込みの値。範囲なら、始まりと終わりの2つで、片方は空でよい */
    record Filter(String column, List<String> values) {}

    record Column(String name, Label label, ValueType valueType) {}

    /** @param values columns と同じ順の値 */
    record Row(String value, String label, List<String> values) {}

    record Page(List<Column> columns, List<Row> rows, int page, boolean hasNext) {}

    record LabelView(String label) {}

    private static final int MAX_OPTIONS = 200;
    private static final int SIZE = 20;
    private static final int MAX_PAGE = 1_000;
    private static final int MAX_TEXT = 200;

    private final RecordTables tables;
    private final TargetDatabase database;
    private final BulkReads bulkReads;

    ReferenceService(RecordTables tables, TargetDatabase database, BulkReads bulkReads) {
        this.tables = tables;
        this.database = database;
        this.bulkReads = bulkReads;
    }

    /** 参照の列でないか、参照先を読めなければ 404 にする。 */
    private Reference require(long userId, String schema, String table, String column) {
        return tables.require(userId, schema, table)
                .column(column)
                .map(RecordColumn::reference)
                .orElseThrow(ApiException::notFound);
    }

    // ---- 選択肢（REC-031）

    Options options(long userId, String schema, String table, String column) {
        Reference reference = require(userId, schema, table, column);
        if (reference.source() != OptionSource.REFERENCE) {
            throw ApiException.notFound();
        }
        Dialect dialect = database.dialect();
        List<ColumnAccess> selected = List.of(reference.value(), reference.label());
        // DISTINCT では、並べ替えの式を断る DB がある
        String grouped = selected.stream()
                .map(found -> dialect.quote(found.name()))
                .distinct()
                .collect(Collectors.joining(", "));
        boolean sortable = reference.label().type().comparable()
                && reference.value().type().comparable();
        Sql sql = select(reference, selected)
                .append(sortable ? " GROUP BY " + grouped : "")
                .append(orderBy(reference))
                .append(" LIMIT " + (MAX_OPTIONS + 1));
        Map<String, String> found = new LinkedHashMap<>();
        // 見出しの違う行が同じ値を持つときは、先に出てきた見出しを使う
        read(sql, selected).forEach(row -> found.putIfAbsent(row.get(0), row.get(1)));
        if (found.size() > MAX_OPTIONS) {
            return new Options(true, List.of());
        }
        bulkReads.check(userId, nameOf(reference), found.size());
        return new Options(
                false,
                found.entrySet().stream()
                        .map(entry -> new Option(entry.getKey(), entry.getValue()))
                        .toList());
    }

    /** 値の入っている行だけを読む {@code SELECT} */
    private static Sql select(Dialect dialect, Reference reference, List<ColumnAccess> columns) {
        return new Sql()
                .append("SELECT "
                        + columns.stream()
                                .map(column -> ValueReader.expression(
                                        dialect, column.name(), column.type().valueType()))
                                .collect(Collectors.joining(", ")))
                .append(" FROM "
                        + dialect.qualified(
                                reference.table().schema(), reference.table().name()))
                .append(" WHERE " + dialect.quote(reference.value().name()) + " IS NOT NULL");
    }

    private Sql select(Reference reference, List<ColumnAccess> columns) {
        return select(database.dialect(), reference, columns);
    }

    /** 見出しの順。同じ見出しは、値の順 */
    private String orderBy(Reference reference) {
        Dialect dialect = database.dialect();
        String keys = Stream.of(reference.label(), reference.value())
                .filter(column -> column.type().comparable())
                .map(ColumnAccess::name)
                .distinct()
                .map(name -> dialect.orderBy(dialect.quote(name), true))
                .collect(Collectors.joining(", "));
        return keys.isEmpty() ? "" : " ORDER BY " + keys;
    }

    private List<List<String>> read(Sql sql, List<ColumnAccess> columns) {
        try {
            return database.read(connection -> {
                try (PreparedStatement statement = sql.prepare(database, connection);
                        ResultSet rs = statement.executeQuery()) {
                    List<List<String>> rows = new ArrayList<>();
                    while (rs.next()) {
                        List<String> row = new ArrayList<>();
                        for (int i = 0; i < columns.size(); i++) {
                            row.add(ValueReader.read(
                                    database.dialect(),
                                    rs,
                                    i + 1,
                                    columns.get(i).type().valueType()));
                        }
                        rows.add(row);
                    }
                    return rows;
                }
            });
        } catch (SQLException e) {
            throw TargetErrors.of(e);
        }
    }

    private static String nameOf(Reference reference) {
        return reference.table().schema() + "." + reference.table().name();
    }

    // ---- 検索して選ぶ（REC-032）

    Page search(long userId, String schema, String table, String column, List<Filter> filters, Integer pageNumber) {
        Reference reference = require(userId, schema, table, column);
        int page = pageNumber == null ? 1 : pageNumber;
        if (page < 1 || page > MAX_PAGE) {
            throw ApiException.validation("page", FieldError.OUT_OF_RANGE);
        }
        List<ColumnAccess> shown = reference.list().isEmpty()
                ? Stream.of(reference.value(), reference.label()).distinct().toList()
                : reference.list();
        List<ColumnAccess> selected = Stream.concat(Stream.of(reference.value(), reference.label()), shown.stream())
                .toList();
        Sql sql = select(reference, selected);
        List<FieldError> errors = new ArrayList<>();
        for (int i = 0; i < (filters == null ? 0 : filters.size()); i++) {
            sql.append(filter(reference, filters.get(i), "filters[" + i + "]", errors));
        }
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        sql.append(orderBy(reference)).append(" LIMIT " + (SIZE + 1) + " OFFSET " + (page - 1) * SIZE);
        List<Row> rows = read(sql, selected).stream()
                .map(values -> new Row(
                        values.get(0),
                        shorten(values.get(1)),
                        values.subList(2, values.size()).stream()
                                .map(ReferenceService::shorten)
                                .toList()))
                .toList();
        boolean hasNext = rows.size() > SIZE;
        List<Row> items = hasNext ? rows.subList(0, SIZE) : rows;
        bulkReads.check(userId, nameOf(reference), items.size());
        return new Page(
                shown.stream()
                        .map(found -> new Column(
                                found.name(),
                                found.definition().label(),
                                found.type().valueType()))
                        .toList(),
                items,
                page,
                hasNext);
    }

    /** @return {@code AND} から始まる句。値を書いていなければ空 */
    private Sql filter(Reference reference, Filter filter, String path, List<FieldError> errors) {
        SearchField field = filter == null
                ? null
                : reference.search().stream()
                        .filter(found -> found.column().name().equals(filter.column()))
                        .findFirst()
                        .orElse(null);
        if (field == null) {
            errors.add(new FieldError(path + ".column", FieldError.NOT_ALLOWED));
            return new Sql();
        }
        List<Condition> conditions = conditions(field, filter.values() == null ? List.of() : filter.values());
        Sql result = new Sql();
        for (Condition condition : conditions) {
            List<FieldError> found = new ArrayList<>();
            RecordColumn column = new RecordColumn(field.column(), null, null, null);
            Sql sql = RecordQuery.condition(database.dialect(), column, condition, path, found);
            errors.addAll(found);
            result.append(" AND ").append(sql);
        }
        return result;
    }

    /** 空の値は、条件にしない。 */
    private static List<Condition> conditions(SearchField field, List<String> values) {
        List<Condition> result = new ArrayList<>();
        List<Operator> operators = switch (field.operator()) {
            case CONTAINS -> List.of(Operator.CONTAINS);
            case RANGE -> List.of(Operator.GE, Operator.LE);
            case EQUALS, CHOICE, IN -> List.of(Operator.EQ);
        };
        for (int i = 0; i < Math.min(values.size(), operators.size()); i++) {
            String value = values.get(i);
            if (value != null && !value.isEmpty()) {
                result.add(new Condition(field.column().name(), operators.get(i), List.of(value)));
            }
        }
        return result;
    }

    private static String shorten(String value) {
        return value == null || value.codePointCount(0, value.length()) <= MAX_TEXT
                ? value
                : value.substring(0, value.offsetByCodePoints(0, MAX_TEXT)) + "…";
    }

    // ---- 見出し（REC-033）

    LabelView label(long userId, String schema, String table, String column, String value) {
        Reference reference = require(userId, schema, table, column);
        Object parsed = ValueParser.parse(reference.value().type(), value).value();
        if (parsed == null) {
            // 値の形が合わなければ、参照先にも無い
            return new LabelView(null);
        }
        List<ColumnAccess> selected = List.of(reference.label());
        Sql sql = select(reference, selected)
                .append(" AND " + database.dialect().quote(reference.value().name()) + " = ")
                .value(parsed)
                .append(" LIMIT 1");
        return new LabelView(read(sql, selected).stream()
                .map(row -> shorten(row.getFirst()))
                .findFirst()
                .orElse(null));
    }
}
