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

import cherry.mastersmith.dsl.DslError.Kind;
import cherry.mastersmith.dsl.DslError.Path;
import cherry.mastersmith.dsl.DslYaml.Document;
import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.path.NodePath;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** 読めた DSL の、版・書式・意味を確かめる（DSL-010 の 4〜6 段目）。 */
@Component
class DslValidator {

    static final String SCHEMA_RESOURCE = "/dsl/dsl-schema-v2.json";

    static final int MAX_PATTERN = 1_000;

    private final Schema schema;

    DslValidator() {
        this(bundledSchema());
    }

    DslValidator(String schemaJson) {
        // 外部の参照を取りに行かない。外部を指すスキーマは、組み立てで失敗する
        SchemaRegistry registry = SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12,
                builder -> builder.schemaLoader(loader -> loader.fetchRemoteResources(false)));
        schema = registry.getSchema(schemaJson, InputFormat.JSON);
        schema.initializeValidators();
    }

    private static String bundledSchema() {
        try (InputStream in = DslValidator.class.getResourceAsStream(SCHEMA_RESOURCE)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * 誤りのあった段で止め、その段の誤りをすべて返す。
     *
     * @param checkMenuDepth メニューの深さを確かめるか。起動時は、深い枝を落として読むため確かめない（DSL-032）
     */
    List<DslError> validate(Document document, boolean checkMenuDepth) {
        List<DslError> errors = checkVersion(document);
        if (errors.isEmpty()) {
            errors = checkSyntax(document);
        }
        return errors.isEmpty() ? new Semantics(document, checkMenuDepth).check() : errors;
    }

    private static List<DslError> checkVersion(Document document) {
        JsonNode version = document.json().path("version");
        Path path = Path.ROOT.child("version");
        String supported = Integer.toString(DslModel.VERSION);
        if (version.isMissingNode() || version.isNull()) {
            return List.of(DslError.of(
                    Kind.UNSUPPORTED_VERSION, document.position(path), path, "dsl.version.missing", supported));
        }
        if (version.isIntegralNumber() && version.bigIntegerValue().toString().equals(supported)) {
            return List.of();
        }
        String written = textOf(version);
        return List.of(DslError.of(
                Kind.UNSUPPORTED_VERSION,
                document.position(path),
                path,
                written.equals("1") ? "dsl.version.first" : "dsl.version.unsupported",
                written,
                supported));
    }

    /** 書かれた値を、文言に入れる形にする。対応と並びの中身は入れない。 */
    private static String textOf(JsonNode value) {
        if (value == null || value.isNull()) {
            return "null";
        }
        if (value.isObject()) {
            return "object";
        }
        if (value.isArray()) {
            return "array";
        }
        return DslError.excerpt(value.isBigDecimal() ? value.decimalValue().toString() : value.asString());
    }

    // ---- 書式

    private List<DslError> checkSyntax(Document document) {
        Set<DslError> errors = new LinkedHashSet<>();
        for (Error error : schema.validate(document.json())) {
            errors.add(describe(error, document));
        }
        return List.copyOf(errors);
    }

    private static DslError describe(Error error, Document document) {
        Path path = pathOf(error.getInstanceLocation());
        String rule = ruleOf(error.getSchemaNode());
        String value = textOf(error.getInstanceNode());
        String keyword = String.valueOf(error.getKeyword());
        if (keyword.equals("additionalProperties")) {
            // 書いた値は文言に入れない。接続先やパスワードを書いてしまった人のため
            Path unknown = path.child(error.getProperty());
            return DslError.of(
                    Kind.SYNTAX,
                    document.position(unknown),
                    unknown,
                    "dsl.syntax.unknownProperty",
                    DslError.excerpt(error.getProperty()));
        }
        record Message(String key, List<String> arguments) {
            private Message(String key, String... arguments) {
                this(key, List.of(arguments));
            }
        }
        Message message = switch (keyword) {
            case "required" -> new Message("dsl.syntax.required", DslError.excerpt(error.getProperty()));
            case "type" -> new Message("dsl.syntax.type", rule, value);
            case "enum", "const" -> new Message("dsl.syntax.enum", value, rule);
            case "minimum" -> new Message("dsl.syntax.minimum", rule, value);
            case "maximum" -> new Message("dsl.syntax.maximum", rule, value);
            case "minLength" -> new Message("dsl.syntax.minLength", rule);
            case "minItems", "minProperties" -> new Message("dsl.syntax.minItems", rule);
            default -> new Message("dsl.syntax.invalid", keyword);
        };
        return DslError.of(
                Kind.SYNTAX,
                document.position(path),
                path,
                message.key(),
                message.arguments().toArray(String[]::new));
    }

    private static Path pathOf(NodePath location) {
        Path path = Path.ROOT;
        for (int i = 0; i < location.getNameCount(); i++) {
            path = path.child(String.valueOf(location.getElement(i)));
        }
        return path;
    }

    private static String ruleOf(JsonNode rule) {
        if (rule != null && rule.isArray()) {
            return StreamSupport.stream(rule.spliterator(), false)
                    .map(DslValidator::textOf)
                    .collect(Collectors.joining(","));
        }
        return textOf(rule);
    }

    // ---- 意味（DSL-011）

    private static final class Semantics {

        private static final Path MENUS = Path.ROOT.child("menus");
        private static final Path SCHEMAS = Path.ROOT.child("schemas");

        private final Document document;
        private final boolean checkMenuDepth;
        private final JsonNode schemas;
        private final List<DslError> errors = new ArrayList<>();
        /** 深すぎるメニューの誤りは、ほかのメニューの誤りの後に並べる */
        private final List<Path> tooDeep = new ArrayList<>();

        /** 今調べているスキーマのテーブル */
        private JsonNode tables;

        private Semantics(Document document, boolean checkMenuDepth) {
            this.document = document;
            this.checkMenuDepth = checkMenuDepth;
            this.schemas = document.json().path("schemas");
        }

        private void error(Path path, String messageKey, String... arguments) {
            errors.add(DslError.of(Kind.SEMANTIC, document.position(path), path, messageKey, arguments));
        }

        private List<DslError> check() {
            if (schemas.size() != 1) {
                error(SCHEMAS, "dsl.semantic.schema.count", Integer.toString(schemas.size()));
            }
            menus(document.json().path("menus"), MENUS, 1);
            if (checkMenuDepth) {
                tooDeep.forEach(
                        path -> error(path, "dsl.semantic.menu.depth", Integer.toString(DslModel.MAX_MENU_DEPTH)));
            }
            for (Map.Entry<String, JsonNode> schema : schemas.properties()) {
                tables = schema.getValue().path("tables");
                Path path = SCHEMAS.child(schema.getKey()).child("tables");
                for (Map.Entry<String, JsonNode> table : tables.properties()) {
                    table(table.getKey(), table.getValue(), path.child(table.getKey()));
                }
            }
            return List.copyOf(errors);
        }

        private void menus(JsonNode items, Path path, int depth) {
            for (int i = 0; i < items.size(); i++) {
                JsonNode item = items.get(i);
                Path at = path.child(i);
                // 深すぎる枝は、いちばん浅いところだけを誤りにする
                if (depth == DslModel.MAX_MENU_DEPTH + 1) {
                    tooDeep.add(at);
                }
                JsonNode table = item.path("table");
                if (table.isObject()) {
                    String schemaName = table.path("schema").asString();
                    String tableName = table.path("name").asString();
                    if (!schemas.path(schemaName).path("tables").has(tableName)) {
                        error(
                                at.child("table"),
                                "dsl.semantic.menu.unknownTable",
                                DslError.excerpt(schemaName + "." + tableName));
                    }
                } else if (item.path("items").isEmpty()) {
                    error(at, "dsl.semantic.menu.empty");
                }
                menus(item.path("items"), at.child("items"), depth + 1);
            }
        }

        private void table(String name, JsonNode table, Path path) {
            columnNames(name, table, table.path("primaryKey"), path.child("primaryKey"));
            JsonNode foreignKeys = table.path("foreignKeys");
            for (int i = 0; i < foreignKeys.size(); i++) {
                foreignKey(
                        name,
                        table,
                        foreignKeys.get(i),
                        path.child("foreignKeys").child(i));
            }
            Set<Integer> orders = new HashSet<>();
            for (Map.Entry<String, JsonNode> entry : table.path("columns").properties()) {
                JsonNode column = entry.getValue();
                Path at = path.child("columns").child(entry.getKey());
                JsonNode order = column.path("list").path("order");
                if (order.isIntegralNumber() && !orders.add(order.intValue())) {
                    error(at.child("list").child("order"), "dsl.semantic.list.duplicateOrder", order.asString());
                }
                options(column, at);
                validations(column.path("validations"), at.child("validations"));
            }
        }

        private void foreignKey(String tableName, JsonNode table, JsonNode foreignKey, Path path) {
            columnNames(tableName, table, foreignKey.path("columns"), path.child("columns"));
            String referenced = foreignKey.path("referencedTable").asString();
            if (knownTable(referenced, path.child("referencedTable"))) {
                columnNames(
                        referenced,
                        tables.path(referenced),
                        foreignKey.path("referencedColumns"),
                        path.child("referencedColumns"));
            }
        }

        private void options(JsonNode column, Path columnPath) {
            String formPart = column.path("formPart").asString();
            JsonNode options = column.path("options");
            String source = options.isObject() ? options.path("source").asString() : "none";
            boolean fits = switch (formPart) {
                case "select", "radio" -> source.equals("FIXED") || source.equals("REFERENCE");
                case "lookup" -> source.equals("LOOKUP");
                default -> source.equals("none");
            };
            if (!fits) {
                error(
                        columnPath.child(options.isObject() ? "options" : "formPart"),
                        "dsl.semantic.options.mismatch",
                        formPart,
                        source);
            }
            Path path = columnPath.child("options");
            if (source.equals("FIXED")) {
                Set<String> values = new HashSet<>();
                JsonNode items = options.path("items");
                for (int i = 0; i < items.size(); i++) {
                    String value = items.get(i).path("value").asString();
                    if (!values.add(value)) {
                        error(
                                path.child("items").child(i).child("value"),
                                "dsl.semantic.options.duplicateValue",
                                DslError.excerpt(value));
                    }
                }
            } else if (!source.equals("none")) {
                reference(options, path);
            }
        }

        private void reference(JsonNode options, Path path) {
            String referenced = options.path("table").asString();
            if (!knownTable(referenced, path.child("table"))) {
                return;
            }
            JsonNode table = tables.path(referenced);
            for (String item : List.of("valueColumn", "labelColumn")) {
                if (options.path(item).isString()) {
                    columnName(referenced, table, options.path(item), path.child(item));
                }
            }
            for (String item : List.of("lookupSearch", "lookupList")) {
                JsonNode entries = options.path(item);
                for (int i = 0; i < entries.size(); i++) {
                    columnName(
                            referenced,
                            table,
                            entries.get(i).path("column"),
                            path.child(item).child(i).child("column"));
                }
            }
        }

        private boolean knownTable(String name, Path path) {
            if (tables.has(name)) {
                return true;
            }
            error(path, "dsl.semantic.reference.unknownTable", DslError.excerpt(name));
            return false;
        }

        private void columnNames(String tableName, JsonNode table, JsonNode names, Path path) {
            for (int i = 0; i < names.size(); i++) {
                columnName(tableName, table, names.get(i), path.child(i));
            }
        }

        private void columnName(String tableName, JsonNode table, JsonNode name, Path path) {
            if (!table.path("columns").has(name.asString())) {
                error(
                        path,
                        "dsl.semantic.reference.unknownColumn",
                        DslError.excerpt(tableName),
                        DslError.excerpt(name.asString()));
            }
        }

        /** 種類ごとの、最初の値と番号 */
        private record Bound(int index, BigDecimal value) {}

        private void validations(JsonNode validations, Path path) {
            for (int i = 0; i < validations.size(); i++) {
                if (validations.get(i).path("type").asString().equals("pattern")) {
                    pattern(
                            validations.get(i).path("value").asString(),
                            path.child(i).child("value"));
                }
            }
            compare(validations, "min", "max", path, "dsl.semantic.validation.minGreaterThanMax");
            compare(
                    validations,
                    "minLength",
                    "maxLength",
                    path,
                    "dsl.semantic.validation.minLengthGreaterThanMaxLength");
        }

        private void pattern(String pattern, Path path) {
            if (pattern.codePointCount(0, pattern.length()) > MAX_PATTERN) {
                error(path, "dsl.semantic.validation.patternTooLong", Integer.toString(MAX_PATTERN));
                return;
            }
            try {
                Pattern.compile(pattern);
            } catch (PatternSyntaxException e) {
                error(path, "dsl.semantic.validation.invalidPattern");
            }
        }

        private void compare(JsonNode validations, String lowerType, String upperType, Path path, String messageKey) {
            Bound lower = bound(validations, lowerType);
            Bound upper = bound(validations, upperType);
            if (lower != null && upper != null && lower.value().compareTo(upper.value()) > 0) {
                error(
                        path.child(Math.max(lower.index(), upper.index())),
                        messageKey,
                        lower.value().toPlainString(),
                        upper.value().toPlainString());
            }
        }

        private static Bound bound(JsonNode validations, String type) {
            for (int i = 0; i < validations.size(); i++) {
                if (validations.get(i).path("type").asString().equals(type)) {
                    return new Bound(i, validations.get(i).path("value").decimalValue());
                }
            }
            return null;
        }
    }
}
