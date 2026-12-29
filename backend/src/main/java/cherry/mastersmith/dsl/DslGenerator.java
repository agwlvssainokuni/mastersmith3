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

import cherry.mastersmith.common.yaml.YamlWriter;
import cherry.mastersmith.common.yaml.YamlWriter.Inline;
import cherry.mastersmith.target.schema.TargetSchema;
import cherry.mastersmith.target.schema.TargetSchema.TargetColumn;
import cherry.mastersmith.target.schema.TargetSchema.TargetForeignKey;
import cherry.mastersmith.target.schema.TargetSchema.TargetTable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 対象DB の構造から DSL を作る（DSL-040・DSL-041）。同じ構造からは、いつも同じバイト列を作る。 */
final class DslGenerator {

    private static final String HEADER = "# generated from the target database schema by MasterSmith\n";

    private static final int SHORT_TEXT = 255;
    private static final int MAX_COMMENT = 4_096;

    /** 型の分類と、入力部品・検索・一覧の初期値。operator が null なら検索しない */
    private enum Category {
        SHORT_TEXT("text", "CONTAINS", true, true, null),
        LONG_TEXT("textarea", "CONTAINS", false, true, null),
        NUMBER("number", "RANGE", true, true, "NUMBER_GROUPED"),
        BOOLEAN("checkbox", "CHOICE", true, true, "BOOLEAN_YES_NO"),
        DATE("date", "RANGE", true, true, "DATE"),
        DATETIME("datetime", "RANGE", true, true, "DATETIME"),
        TIME("text", "EQUALS", true, true, "TIME"),
        OTHER("text", null, false, false, null);

        private final String formPart;
        private final String operator;
        private final boolean listed;
        private final boolean detailed;
        private final String format;

        Category(String formPart, String operator, boolean listed, boolean detailed, String format) {
            this.formPart = formPart;
            this.operator = operator;
            this.listed = listed;
            this.detailed = detailed;
            this.format = format;
        }

        private static Category of(TargetColumn column) {
            return switch (column.type().toLowerCase(Locale.ROOT).replace(" unsigned", "")) {
                case "char", "varchar", "nchar", "nvarchar", "bpchar" ->
                    column.length() != null && column.length() <= DslGenerator.SHORT_TEXT ? SHORT_TEXT : LONG_TEXT;
                case "tinytext", "text", "mediumtext", "longtext", "clob" -> LONG_TEXT;
                case "boolean", "bool" -> BOOLEAN;
                case "tinyint" -> column.singleBoolean() ? BOOLEAN : NUMBER;
                case "bit" -> Integer.valueOf(1).equals(column.precision()) ? BOOLEAN : OTHER;
                case "smallint",
                        "mediumint",
                        "int",
                        "integer",
                        "bigint",
                        "decimal",
                        "numeric",
                        "float",
                        "double",
                        "real",
                        "int2",
                        "int4",
                        "int8",
                        "float4",
                        "float8" -> NUMBER;
                case "date" -> DATE;
                case "datetime", "timestamp", "timestamptz" -> DATETIME;
                case "time", "timetz" -> TIME;
                default -> OTHER;
            };
        }
    }

    private DslGenerator() {}

    static byte[] generate(TargetSchema schema) {
        List<Map<String, Object>> menus = new ArrayList<>();
        Map<String, Object> tables = new LinkedHashMap<>();
        for (TargetTable table : schema.tables()) {
            Object label = label(table.comment(), table.name());
            Map<String, Object> menu = new LinkedHashMap<>();
            menu.put("label", label);
            menu.put("table", inline("schema", schema.name(), "name", table.name()));
            menus.add(menu);
            tables.put(table.name(), table(schema, table));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("label", label(null, schema.name()));
        body.put("tables", tables);
        Map<String, Object> document = new LinkedHashMap<>();
        document.put("version", DslModel.VERSION);
        document.put("menus", menus);
        document.put("schemas", Map.of(schema.name(), body));
        return (HEADER + YamlWriter.write(document)).getBytes(StandardCharsets.UTF_8);
    }

    private static Inline inline(Object... namesAndValues) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            values.put((String) namesAndValues[i], namesAndValues[i + 1]);
        }
        return new Inline(values);
    }

    private static Inline label(String comment, String name) {
        String text = comment == null ? "" : comment.replaceAll("[\\p{Cntrl}&&[^\n\t]]", "");
        if (text.codePointCount(0, text.length()) > MAX_COMMENT) {
            text = text.substring(0, text.offsetByCodePoints(0, MAX_COMMENT));
        }
        return inline("ja", text.isBlank() ? name : text, "en", name);
    }

    private static Map<String, Object> table(TargetSchema schema, TargetTable table) {
        List<TargetForeignKey> foreignKeys = table.foreignKeys().stream()
                .filter(key -> refersToKnownColumns(schema, key))
                .toList();
        Map<String, Object> columns = new LinkedHashMap<>();
        int order = 0;
        for (TargetColumn column : table.columns()) {
            boolean listed = Category.of(column).listed;
            order += listed ? 1 : 0;
            columns.put(column.name(), column(table, column, foreignKeys, listed ? order : null));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("label", label(table.comment(), table.name()));
        result.put("view", table.view());
        result.put("primaryKey", table.primaryKey());
        result.put(
                "foreignKeys",
                foreignKeys.stream()
                        .map(key -> inline(
                                "columns", key.columns(),
                                "referencedTable", key.referencedTable(),
                                "referencedColumns", key.referencedColumns()))
                        .toList());
        result.put("columns", columns);
        return result;
    }

    /** 参照先を読む権限が無いと、構造に出てこないことがある。 */
    private static boolean refersToKnownColumns(TargetSchema schema, TargetForeignKey key) {
        return schema.table(key.referencedTable())
                .filter(table -> key.referencedColumns().stream()
                        .allMatch(name -> table.column(name).isPresent()))
                .isPresent();
    }

    private static Map<String, Object> column(
            TargetTable table, TargetColumn column, List<TargetForeignKey> foreignKeys, Integer order) {
        Category category = Category.of(column);
        TargetForeignKey reference = foreignKeys.stream()
                .filter(key -> key.columns().equals(List.of(column.name())))
                .findFirst()
                .orElse(null);
        String operator = category.operator;
        if (reference != null) {
            operator = "CHOICE";
        } else if (operator != null && table.primaryKey().contains(column.name())) {
            operator = "EQUALS";
        }
        boolean sorted =
                !table.primaryKey().isEmpty() && table.primaryKey().getFirst().equals(column.name()) && category.listed;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("label", label(column.comment(), column.name()));
        result.put(
                "dbType",
                inline(
                        "name", column.type(),
                        "length", column.length(),
                        "precision", column.usualPrecision() ? null : column.precision(),
                        "scale", column.scale(),
                        "nullable", column.nullable()));
        result.put("formPart", reference == null ? category.formPart : "select");
        result.put(
                "search",
                inline("enabled", operator != null, "operator", operator, "default", null, "collapsed", false));
        result.put(
                "list",
                inline(
                        "visible",
                        category.listed,
                        "order",
                        order,
                        "width",
                        null,
                        "sortable",
                        category.listed,
                        "defaultSort",
                        sorted ? "ASC" : null,
                        "format",
                        category.format));
        result.put("detail", inline("visible", category.detailed));
        List<Inline> validations = new ArrayList<>();
        if (!column.nullable() && !column.filledByDatabase()) {
            validations.add(inline("type", "required", "origin", "DB"));
        }
        if ((category == Category.SHORT_TEXT || category == Category.LONG_TEXT) && column.length() != null) {
            validations.add(inline("type", "maxLength", "value", column.length(), "origin", "DB"));
        }
        result.put("validations", validations);
        result.put(
                "options",
                reference == null
                        ? null
                        : inline(
                                "source", "REFERENCE",
                                "table", reference.referencedTable(),
                                "valueColumn", reference.referencedColumns().getFirst(),
                                "labelColumn", reference.referencedColumns().getFirst()));
        return result;
    }
}
