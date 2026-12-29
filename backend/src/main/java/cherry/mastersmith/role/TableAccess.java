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
package cherry.mastersmith.role;

import cherry.mastersmith.dsl.DslModel;
import cherry.mastersmith.target.dialect.Dialect;
import cherry.mastersmith.target.value.ColumnType;
import java.util.List;
import java.util.Optional;

/**
 * 見えるテーブル1つと、作業ロールでできること（ROL-012）。
 *
 * @param stableOrder 行の順を決めるために、並びの最後に足す主キーの列の名前
 * @param columns 読める列（DSL の順）。読めない列は、あることも伝えない
 * @param open 主キーで1行を指せない理由。指せるなら null
 * @param create 行を作れない理由。作れるなら null
 * @param update 行を変えられない理由。変えられるなら null（列ごとの理由は {@link ColumnAccess#update}）
 * @param delete 行を消せない理由。消せるなら null
 */
public record TableAccess(
        String schema,
        String name,
        DslModel.Table definition,
        List<String> stableOrder,
        List<ColumnAccess> columns,
        Denial open,
        Denial create,
        Denial update,
        Denial delete) {

    public Optional<ColumnAccess> column(String columnName) {
        return columns.stream()
                .filter(column -> column.name().equals(columnName))
                .findFirst();
    }

    /** 主キーの列（キーの中の順）。1行を指せるテーブルでだけ使う */
    public List<ColumnAccess> primaryKey() {
        return definition.primaryKey().stream()
                .map(key -> column(key).orElseThrow())
                .toList();
    }

    static TableAccess of(
            String schema, String name, DslModel.Table table, Settings settings, Dialect dialect, boolean writable) {
        Scope scope = Scope.table(schema, name);
        Denial open = open(schema, name, table, settings, dialect);
        Denial write = table.view() ? Denial.VIEW : writable ? null : Denial.WRITE_NOT_CONFIGURED;
        Denial create = first(write, settings.create(scope).value() ? null : Denial.NO_PERMISSION);
        Denial update = first(write, open);
        Denial delete = first(update, settings.delete(scope).value() ? null : Denial.NO_PERMISSION);
        List<ColumnAccess> columns = table.columns().entrySet().stream()
                .filter(entry -> level(schema, name, entry.getKey(), settings).allows(MainLevel.READ))
                .map(entry -> {
                    DslModel.Column column = entry.getValue();
                    ColumnType type = type(column, dialect);
                    boolean key = table.primaryKey().contains(entry.getKey());
                    Denial input = input(level(schema, name, entry.getKey(), settings), column, type);
                    return new ColumnAccess(
                            entry.getKey(),
                            column,
                            type,
                            key,
                            first(update, key ? Denial.PRIMARY_KEY : input),
                            first(create, input));
                })
                .toList();
        List<String> stableOrder = table.primaryKey().stream()
                .filter(key -> type(table.columns().get(key), dialect).comparable())
                .toList();
        return new TableAccess(schema, name, table, stableOrder, columns, open, create, update, delete);
    }

    private static Denial first(Denial one, Denial other) {
        return one != null ? one : other;
    }

    private static MainLevel level(String schema, String table, String column, Settings settings) {
        return settings.main(new Scope(schema, table, column)).value();
    }

    private static ColumnType type(DslModel.Column column, Dialect dialect) {
        DslModel.DbType type = column.dbType();
        return ColumnType.of(
                dialect,
                type.name(),
                type.length(),
                type.precision(),
                type.scale(),
                column.formPart().isBoolean());
    }

    private static Denial open(String schema, String name, DslModel.Table table, Settings settings, Dialect dialect) {
        if (table.primaryKey().isEmpty()) {
            return Denial.NO_PRIMARY_KEY;
        }
        if (!table.primaryKey().stream()
                .allMatch(key -> level(schema, name, key, settings).allows(MainLevel.READ)
                        && table.columns().get(key).formPart() != DslModel.FormPart.PASSWORD)) {
            return Denial.PRIMARY_KEY_NOT_READABLE;
        }
        return table.primaryKey().stream()
                        .map(key -> type(table.columns().get(key), dialect))
                        .allMatch(type -> type.comparable() && type.valueType().isEditable())
                ? null
                : Denial.PRIMARY_KEY_NOT_COMPARABLE;
    }

    private static Denial input(MainLevel level, DslModel.Column column, ColumnType type) {
        if (!level.allows(MainLevel.FULL)) {
            return Denial.NO_PERMISSION;
        }
        if (!column.detail().visible()) {
            return Denial.HIDDEN_BY_DSL;
        }
        return type.valueType().isEditable() ? null : Denial.UNSUPPORTED_TYPE;
    }
}
