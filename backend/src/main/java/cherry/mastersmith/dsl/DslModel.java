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

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 検証を通った DSL（DSL-002）。項目の名前と形は、書式の版 2 と同じ。
 *
 * <p>名前と値の対応は、DSL に書いてある順を保つ。変えられない。
 */
public record DslModel(int version, List<Menu> menus, Map<String, Schema> schemas) {

    /** 書式の版 */
    public static final int VERSION = 2;

    /** メニューの深さの上限 */
    public static final int MAX_MENU_DEPTH = 5;

    public DslModel {
        menus = list(menus);
        schemas = map(schemas);
    }

    /** 検証を通った DSL のスキーマは、ちょうど1つ */
    @JsonIgnore
    public String schemaName() {
        return schemas.keySet().iterator().next();
    }

    @JsonIgnore
    public Schema schema() {
        return schemas.values().iterator().next();
    }

    public Optional<Table> table(String schema, String table) {
        return Optional.ofNullable(schemas.get(schema))
                .map(found -> found.tables().get(table));
    }

    private static <T> List<T> list(List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    private static <T> Map<String, T> map(Map<String, T> values) {
        return Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    /** 日本語と英語の表示名。空なら「未設定」 */
    public record Label(String ja, String en) {}

    /** @param table 指すテーブル。無ければ null @param items 子の項目 */
    public record Menu(Label label, String icon, TableRef table, List<Menu> items) {

        public Menu {
            items = list(items);
        }
    }

    public record TableRef(String schema, String name) {}

    public record Schema(Label label, Map<String, Table> tables) {

        public Schema {
            tables = map(tables);
        }
    }

    public record Table(
            Label label,
            boolean view,
            List<String> primaryKey,
            List<ForeignKey> foreignKeys,
            Map<String, Column> columns) {

        public Table {
            primaryKey = list(primaryKey);
            foreignKeys = list(foreignKeys);
            columns = map(columns);
        }
    }

    public record ForeignKey(List<String> columns, String referencedTable, List<String> referencedColumns) {

        public ForeignKey {
            columns = list(columns);
            referencedColumns = list(referencedColumns);
        }
    }

    public record Column(
            Label label,
            DbType dbType,
            FormPart formPart,
            Search search,
            ListView list,
            Detail detail,
            List<Validation> validations,
            Options options) {

        public Column {
            validations = DslModel.list(validations);
        }

        /** その種類の検証。無ければ空。2つ以上あれば最初のもの */
        public Optional<Validation> validation(ValidationType type) {
            return validations.stream()
                    .filter(validation -> validation.type() == type)
                    .findFirst();
        }
    }

    public record DbType(String name, Integer length, Integer precision, Integer scale, boolean nullable) {}

    public enum FormPart {
        @JsonProperty("text")
        TEXT,
        @JsonProperty("textarea")
        TEXTAREA,
        @JsonProperty("checkbox")
        CHECKBOX,
        @JsonProperty("switch")
        SWITCH,
        @JsonProperty("radio")
        RADIO,
        @JsonProperty("select")
        SELECT,
        @JsonProperty("date")
        DATE,
        @JsonProperty("datetime")
        DATETIME,
        @JsonProperty("number")
        NUMBER,
        @JsonProperty("password")
        PASSWORD,
        @JsonProperty("lookup")
        LOOKUP;

        public boolean isBoolean() {
            return this == CHECKBOX || this == SWITCH;
        }
    }

    public enum SearchOperator {
        EQUALS,
        CONTAINS,
        RANGE,
        CHOICE,
        IN
    }

    /** @param defaultValue 検索の欄の初期値。無ければ null */
    public record Search(
            boolean enabled,
            SearchOperator operator,
            @JsonProperty("default") String defaultValue,
            boolean collapsed) {}

    public enum SortDirection {
        ASC,
        DESC
    }

    public enum Format {
        DATE,
        DATETIME,
        TIME,
        NUMBER_GROUPED,
        BOOLEAN_YES_NO,
        BOOLEAN_ON_OFF
    }

    public record ListView(
            boolean visible,
            Integer order,
            Integer width,
            boolean sortable,
            SortDirection defaultSort,
            Format format) {}

    public record Detail(boolean visible) {}

    public enum ValidationType {
        @JsonProperty("required")
        REQUIRED,
        @JsonProperty("minLength")
        MIN_LENGTH,
        @JsonProperty("maxLength")
        MAX_LENGTH,
        @JsonProperty("min")
        MIN,
        @JsonProperty("max")
        MAX,
        @JsonProperty("pattern")
        PATTERN,
        @JsonProperty("unique")
        UNIQUE
    }

    public enum Origin {
        DB,
        MANUAL
    }

    /** @param value 数か正規表現。{@code required} と {@code unique} では null */
    public record Validation(ValidationType type, Object value, Origin origin, Label message) {

        @JsonIgnore
        public BigDecimal number() {
            return new BigDecimal(value.toString());
        }
    }

    public enum OptionSource {
        FIXED,
        REFERENCE,
        LOOKUP
    }

    /** 選択肢の出どころ。使わない項目は、null か空 */
    public record Options(
            OptionSource source,
            List<OptionItem> items,
            String table,
            String valueColumn,
            String labelColumn,
            List<LookupSearch> lookupSearch,
            List<LookupColumn> lookupList) {

        public Options {
            items = list(items);
            lookupSearch = list(lookupSearch);
            lookupList = list(lookupList).stream()
                    .sorted(Comparator.comparingInt(LookupColumn::order))
                    .toList();
        }

        @JsonIgnore
        public boolean isReference() {
            return source != OptionSource.FIXED;
        }
    }

    public record OptionItem(String value, Label label) {}

    public record LookupSearch(String column, SearchOperator operator) {}

    public record LookupColumn(String column, int order) {}
}
