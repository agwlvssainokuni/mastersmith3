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

import cherry.mastersmith.common.security.OpaqueTokens;
import cherry.mastersmith.dsl.DslModel;
import cherry.mastersmith.dsl.DslModel.FormPart;
import cherry.mastersmith.dsl.DslModel.Label;
import cherry.mastersmith.dsl.DslModel.ListView;
import cherry.mastersmith.dsl.DslModel.OptionItem;
import cherry.mastersmith.dsl.DslModel.OptionSource;
import cherry.mastersmith.dsl.DslModel.SearchOperator;
import cherry.mastersmith.dsl.DslModel.ValidationType;
import cherry.mastersmith.record.RecordQuery.Operator;
import cherry.mastersmith.record.RecordQuery.Sort;
import cherry.mastersmith.role.ColumnAccess;
import cherry.mastersmith.role.Denial;
import cherry.mastersmith.target.ValueType;
import java.util.List;

/**
 * 画面に渡す、テーブルの定義（REC-001）。
 *
 * @param version 定義の版。権限か DSL が変わって、画面の決まりが変わると変わる
 * @param open 主キーで1行を指せない理由。指せるなら null
 * @param create 行を作れない理由
 * @param update 行を変えられない理由。列ごとの理由は、列に付ける
 * @param delete 行を消せない理由
 */
record RecordDefinition(
        String version,
        String schema,
        String name,
        Label label,
        boolean view,
        Denial open,
        Denial create,
        Denial update,
        Denial delete,
        List<Sort> defaultSort,
        List<Column> columns) {

    /**
     * @param required 作るとき、必ず値を入れる列か
     * @param shown 一覧か詳細に出す列か。出さない列も、条件には使える
     * @param secret 値を出さない列か
     * @param operators 条件を足すときに使える比べ方
     * @param options 固定の選択肢
     */
    record Column(
            String name,
            Label label,
            String type,
            ValueType valueType,
            Integer maxLength,
            Integer precision,
            Integer scale,
            boolean nullable,
            boolean primaryKey,
            boolean required,
            boolean shown,
            boolean secret,
            FormPart formPart,
            ListView list,
            SearchView search,
            boolean detailVisible,
            List<Operator> operators,
            List<OptionItem> options,
            List<ValidationView> validations,
            ReferenceView reference,
            Denial update,
            Denial create) {}

    /** 検索の欄に最初から出す条件（REC-010）。@param defaultValue 初期値。無ければ null */
    record SearchView(SearchOperator operator, String defaultValue, boolean collapsed) {}

    record ValidationView(ValidationType type, Object value, Label message) {}

    /** 値を選ぶ参照先（REC-030）。@param search 検索して選ぶときの条件 */
    record ReferenceView(OptionSource source, Label label, List<SearchField> search) {}

    record SearchField(String name, Label label, ValueType valueType, SearchOperator operator) {}

    static RecordDefinition of(RecordTable table) {
        RecordDefinition definition = new RecordDefinition(
                "",
                table.access().schema(),
                table.access().name(),
                table.access().definition().label(),
                table.access().definition().view(),
                table.access().open(),
                table.access().create(),
                table.access().update(),
                table.access().delete(),
                table.defaultSort(),
                table.columns().stream().map(RecordDefinition::column).toList());
        return definition.withVersion(OpaqueTokens.hash(definition.toString()));
    }

    private static Column column(RecordColumn column) {
        DslModel.Column definition = column.definition();
        return new Column(
                column.name(),
                definition.label(),
                definition.dbType().name(),
                column.valueType(),
                column.maxLength(),
                column.type().precision(),
                column.type().scale(),
                column.nullable(),
                column.primaryKey(),
                column.required(),
                column.shown(),
                !column.readable(),
                definition.formPart(),
                definition.list(),
                search(column),
                definition.detail().visible(),
                RecordQuery.operatorsOf(column).stream().sorted().toList(),
                column.choices(),
                definition.validations().stream()
                        .map(rule -> new ValidationView(rule.type(), rule.value(), rule.message()))
                        .toList(),
                column.reference() == null ? null : reference(column.reference()),
                column.update(),
                column.create());
    }

    /** 型に合わない比べ方の欄は出さない。 */
    private static SearchView search(RecordColumn column) {
        DslModel.Search search = column.definition().search();
        if (!search.enabled() || search.operator() == null || !RecordQuery.isComparable(column)) {
            return null;
        }
        boolean suits = switch (search.operator()) {
            case CONTAINS -> column.valueType() == ValueType.STRING;
            case RANGE -> RecordQuery.isOrdered(column.valueType());
            case EQUALS, CHOICE, IN -> true;
        };
        return suits ? new SearchView(search.operator(), search.defaultValue(), search.collapsed()) : null;
    }

    private static ReferenceView reference(Reference reference) {
        return new ReferenceView(
                reference.source(),
                reference.table().definition().label(),
                reference.search().stream()
                        .map(field -> {
                            ColumnAccess column = field.column();
                            return new SearchField(
                                    column.name(),
                                    column.definition().label(),
                                    column.type().valueType(),
                                    field.operator());
                        })
                        .toList());
    }

    private RecordDefinition withVersion(String value) {
        return new RecordDefinition(
                value, schema, name, label, view, open, create, update, delete, defaultSort, columns);
    }
}
