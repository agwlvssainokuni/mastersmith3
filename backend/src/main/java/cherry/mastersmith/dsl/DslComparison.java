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
package cherry.mastersmith.dsl;

import cherry.mastersmith.dsl.DslModel.Column;
import cherry.mastersmith.dsl.DslModel.DbType;
import cherry.mastersmith.dsl.DslModel.Label;
import cherry.mastersmith.dsl.DslModel.Menu;
import cherry.mastersmith.dsl.DslModel.Schema;
import cherry.mastersmith.dsl.DslModel.Table;
import cherry.mastersmith.target.schema.TargetSchema;
import cherry.mastersmith.target.schema.TargetSchema.TargetColumn;
import cherry.mastersmith.target.schema.TargetSchema.TargetTable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** プレビューで見せるもの（DSL-031）。要約・適用中との差・対象DB との違い。 */
final class DslComparison {

    private static final int MAX_MISSING = 100;

    private DslComparison() {}

    // ---- 要約

    record MissingLabel(String path, String language) {}

    /** @param missingLabels 表示名の足りない場所の、先頭の 100 件 @param missingLabelCount 全部の件数 */
    record Summary(
            int tables,
            int views,
            int columns,
            List<Menu> menus,
            List<MissingLabel> missingLabels,
            int missingLabelCount) {}

    static Summary summarize(DslModel model) {
        List<MissingLabel> missing = new ArrayList<>();
        String schemaPath = "schemas." + model.schemaName();
        missing(missing, model.schema().label(), schemaPath);
        missingInMenus(missing, model.menus(), "menus.");
        int views = 0;
        int columns = 0;
        for (var table : model.schema().tables().entrySet()) {
            String tablePath = schemaPath + ".tables." + table.getKey();
            missing(missing, table.getValue().label(), tablePath);
            views += table.getValue().view() ? 1 : 0;
            for (var column : table.getValue().columns().entrySet()) {
                columns++;
                String columnPath = tablePath + ".columns." + column.getKey();
                missing(missing, column.getValue().label(), columnPath);
                if (column.getValue().options() != null) {
                    var items = column.getValue().options().items();
                    for (int i = 0; i < items.size(); i++) {
                        missing(missing, items.get(i).label(), columnPath + ".options.items." + i);
                    }
                }
            }
        }
        return new Summary(
                model.schema().tables().size() - views,
                views,
                columns,
                model.menus(),
                missing.stream().limit(MAX_MISSING).toList(),
                missing.size());
    }

    private static void missingInMenus(List<MissingLabel> missing, List<Menu> menus, String path) {
        for (int i = 0; i < menus.size(); i++) {
            missing(missing, menus.get(i).label(), path + i);
            missingInMenus(missing, menus.get(i).items(), path + i + ".items.");
        }
    }

    private static void missing(List<MissingLabel> missing, Label label, String path) {
        if (label.ja().isBlank()) {
            missing.add(new MissingLabel(path + ".label", "ja"));
        }
        if (label.en().isBlank()) {
            missing.add(new MissingLabel(path + ".label", "en"));
        }
    }

    // ---- 差

    enum Change {
        ADDED,
        REMOVED,
        CHANGED,
        UNCHANGED
    }

    /** @param items 変わった項目の名前（例 {@code list.order}） */
    record ColumnDiff(String name, Change change, List<String> items) {}

    /** @param columns 変わった列だけ */
    record TableDiff(String name, Label label, Change change, List<String> items, List<ColumnDiff> columns) {}

    record SchemaDiff(String name, Label label, Change change, List<TableDiff> tables) {}

    private static final Map<String, Function<Column, Object>> COLUMN_ITEMS = columnItems();

    private static Map<String, Function<Column, Object>> columnItems() {
        Map<String, Function<Column, Object>> items = new LinkedHashMap<>();
        items.put("label.ja", column -> column.label().ja());
        items.put("label.en", column -> column.label().en());
        items.put("dbType.name", column -> column.dbType().name());
        items.put("dbType.length", column -> column.dbType().length());
        items.put("dbType.precision", column -> column.dbType().precision());
        items.put("dbType.scale", column -> column.dbType().scale());
        items.put("dbType.nullable", column -> column.dbType().nullable());
        items.put("formPart", Column::formPart);
        items.put("search.enabled", column -> column.search().enabled());
        items.put("search.operator", column -> column.search().operator());
        items.put("search.default", column -> column.search().defaultValue());
        items.put("search.collapsed", column -> column.search().collapsed());
        items.put("list.visible", column -> column.list().visible());
        items.put("list.order", column -> column.list().order());
        items.put("list.width", column -> column.list().width());
        items.put("list.sortable", column -> column.list().sortable());
        items.put("list.defaultSort", column -> column.list().defaultSort());
        items.put("list.format", column -> column.list().format());
        items.put("detail.visible", column -> column.detail().visible());
        items.put("validations", Column::validations);
        items.put("options", Column::options);
        return items;
    }

    private static final Map<String, Function<Table, Object>> TABLE_ITEMS = tableItems();

    private static Map<String, Function<Table, Object>> tableItems() {
        Map<String, Function<Table, Object>> items = new LinkedHashMap<>();
        items.put("label.ja", table -> table.label().ja());
        items.put("label.en", table -> table.label().en());
        items.put("view", Table::view);
        items.put("primaryKey", Table::primaryKey);
        items.put("foreignKeys", Table::foreignKeys);
        return items;
    }

    private static <T> List<String> changedItems(Map<String, Function<T, Object>> items, T before, T after) {
        return items.entrySet().stream()
                .filter(item -> !Objects.equals(
                        item.getValue().apply(before), item.getValue().apply(after)))
                .map(Map.Entry::getKey)
                .toList();
    }

    /** 後のものの順に並べ、減ったものを、前のものの順で後ろに付ける。 */
    private static Set<String> names(Map<String, ?> before, Map<String, ?> after) {
        Set<String> names = new LinkedHashSet<>(after.keySet());
        names.addAll(before.keySet());
        return names;
    }

    /** @param before 適用中の DSL。無ければ null */
    static List<SchemaDiff> diff(DslModel before, DslModel after) {
        Map<String, Schema> old = before == null ? Map.of() : before.schemas();
        return names(old, after.schemas()).stream()
                .map(name -> schema(name, old.get(name), after.schemas().get(name)))
                .toList();
    }

    private static SchemaDiff schema(String name, Schema before, Schema after) {
        Map<String, Table> old = before == null ? Map.of() : before.tables();
        Map<String, Table> now = after == null ? Map.of() : after.tables();
        List<TableDiff> tables = names(old, now).stream()
                .map(table -> table(table, old.get(table), now.get(table)))
                .toList();
        Change change = change(before, after, () -> !before.label().equals(after.label()));
        return new SchemaDiff(name, (after == null ? before : after).label(), change, tables);
    }

    private interface Condition {
        boolean holds();
    }

    private static Change change(Object before, Object after, Condition changed) {
        if (before == null) {
            return Change.ADDED;
        }
        if (after == null) {
            return Change.REMOVED;
        }
        return changed.holds() ? Change.CHANGED : Change.UNCHANGED;
    }

    private static TableDiff table(String name, Table before, Table after) {
        Map<String, Column> old = before == null ? Map.of() : before.columns();
        Map<String, Column> now = after == null ? Map.of() : after.columns();
        List<ColumnDiff> columns = names(old, now).stream()
                .map(column -> column(column, old.get(column), now.get(column)))
                .filter(column -> column.change() != Change.UNCHANGED)
                .toList();
        List<String> items = before == null || after == null ? List.of() : changedItems(TABLE_ITEMS, before, after);
        Change change = change(before, after, () -> !items.isEmpty() || !columns.isEmpty());
        return new TableDiff(name, (after == null ? before : after).label(), change, items, columns);
    }

    private static ColumnDiff column(String name, Column before, Column after) {
        List<String> items = before == null || after == null ? List.of() : changedItems(COLUMN_ITEMS, before, after);
        return new ColumnDiff(name, change(before, after, () -> !items.isEmpty()), items);
    }

    // ---- 対象DB との違い

    enum WarningKind {
        TARGET_UNCONFIGURED,
        TARGET_UNAVAILABLE,
        SCHEMA_MISMATCH,
        TABLE_MISSING,
        COLUMN_MISSING,
        TYPE_MISMATCH
    }

    record Warning(WarningKind kind, String path, List<String> arguments) {

        static Warning of(WarningKind kind, String path, String... arguments) {
            return new Warning(kind, path, List.of(arguments));
        }
    }

    static List<Warning> warnings(DslModel model, TargetSchema target) {
        String path = "schemas." + model.schemaName();
        if (!model.schemaName().equals(target.name())) {
            return List.of(Warning.of(WarningKind.SCHEMA_MISMATCH, path, model.schemaName()));
        }
        List<Warning> warnings = new ArrayList<>();
        model.schema().tables().forEach((name, table) -> {
            String tablePath = path + ".tables." + name;
            TargetTable found = target.table(name).orElse(null);
            if (found == null) {
                warnings.add(Warning.of(WarningKind.TABLE_MISSING, tablePath, name));
                return;
            }
            table.columns().forEach((columnName, column) -> {
                String columnPath = tablePath + ".columns." + columnName;
                TargetColumn actual = found.column(columnName).orElse(null);
                if (actual == null) {
                    warnings.add(Warning.of(WarningKind.COLUMN_MISSING, columnPath, name, columnName));
                } else if (!fits(column.dbType(), actual)) {
                    warnings.add(Warning.of(
                            WarningKind.TYPE_MISMATCH,
                            columnPath,
                            name,
                            columnName,
                            describe(
                                    column.dbType().name(),
                                    column.dbType().length(),
                                    column.dbType().precision(),
                                    column.dbType().scale()),
                            describe(actual.type(), actual.length(), actual.precision(), actual.scale())));
                }
            });
        });
        return warnings;
    }

    /** 長さと桁は、DSL に書いてあるものだけを比べる。 */
    private static boolean fits(DbType written, TargetColumn actual) {
        return written.name().equalsIgnoreCase(actual.type())
                && (written.length() == null || written.length().equals(actual.length()))
                && (written.precision() == null || written.precision().equals(actual.precision()))
                && (written.scale() == null || written.scale().equals(actual.scale()));
    }

    private static String describe(String name, Integer length, Integer precision, Integer scale) {
        if (length != null) {
            return name + "(" + length + ")";
        }
        if (precision != null) {
            return name + "(" + precision + (scale == null ? "" : "," + scale) + ")";
        }
        return name;
    }
}
