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

import cherry.mastersmith.dsl.DslModel;
import cherry.mastersmith.dsl.DslModel.LookupColumn;
import cherry.mastersmith.dsl.DslModel.LookupSearch;
import cherry.mastersmith.dsl.DslModel.OptionSource;
import cherry.mastersmith.dsl.DslModel.SearchOperator;
import cherry.mastersmith.role.Access;
import cherry.mastersmith.role.ColumnAccess;
import cherry.mastersmith.role.TableAccess;
import cherry.mastersmith.target.ValueType;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 値を選べる参照先（REC-030）。DSL から決め、要求では受け取らない。
 *
 * @param value 入れる値の列
 * @param label 見出しの列。DSL に無ければ、値の列と同じ
 * @param search 検索して選ぶときの条件の列
 * @param list 検索して選ぶときに並べる列
 */
record Reference(
        OptionSource source,
        TableAccess table,
        ColumnAccess value,
        ColumnAccess label,
        List<SearchField> search,
        List<ColumnAccess> list) {

    record SearchField(ColumnAccess column, SearchOperator operator) {}

    /** @return 参照先のテーブルか、値・見出しの列を読めなければ空 */
    static Optional<Reference> of(Access access, String schema, DslModel.Options options) {
        if (!access.canSee(schema, options.table())) {
            return Optional.empty();
        }
        TableAccess table = access.table(schema, options.table());
        ColumnAccess value = readable(table, options.valueColumn());
        ColumnAccess label = readable(table, Objects.requireNonNullElse(options.labelColumn(), options.valueColumn()));
        if (value == null || label == null) {
            return Optional.empty();
        }
        return Optional.of(new Reference(
                options.source(), table, value, label, search(table, options, value, label), list(table, options)));
    }

    private static ColumnAccess readable(TableAccess table, String name) {
        return table.column(name)
                .filter(column -> !column.secret() && column.type().valueType() != ValueType.BINARY)
                .orElse(null);
    }

    /** 読めない列は、条件にも一覧にも出さない。 */
    private static List<SearchField> search(
            TableAccess table, DslModel.Options options, ColumnAccess value, ColumnAccess label) {
        Stream<LookupSearch> fields = options.lookupSearch().isEmpty()
                ? Stream.of(value, label)
                        .map(ColumnAccess::name)
                        .distinct()
                        .map(name -> new LookupSearch(name, SearchOperator.CONTAINS))
                : options.lookupSearch().stream();
        List<SearchField> result = new ArrayList<>();
        Set<String> names = new LinkedHashSet<>();
        fields.forEach(field -> {
            ColumnAccess column = readable(table, field.column());
            if (column != null && column.type().comparable() && names.add(column.name())) {
                result.add(new SearchField(column, operator(column.type().valueType(), field.operator())));
            }
        });
        return result;
    }

    /** 型に合わない比べ方は、「等しい」にする。 */
    private static SearchOperator operator(ValueType type, SearchOperator operator) {
        return switch (operator) {
            case CONTAINS -> type == ValueType.STRING ? operator : SearchOperator.EQUALS;
            case RANGE -> RecordQuery.isOrdered(type) ? operator : SearchOperator.EQUALS;
            case EQUALS, CHOICE, IN -> SearchOperator.EQUALS;
        };
    }

    private static List<ColumnAccess> list(TableAccess table, DslModel.Options options) {
        return options.lookupList().stream()
                .map(LookupColumn::column)
                .distinct()
                .map(name -> readable(table, name))
                .filter(Objects::nonNull)
                .toList();
    }
}
