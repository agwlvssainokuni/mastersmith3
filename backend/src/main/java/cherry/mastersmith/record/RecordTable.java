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
import cherry.mastersmith.dsl.DslModel.SortDirection;
import cherry.mastersmith.record.RecordQuery.Sort;
import cherry.mastersmith.role.Access;
import cherry.mastersmith.role.ColumnAccess;
import cherry.mastersmith.role.Denial;
import cherry.mastersmith.role.TableAccess;
import cherry.mastersmith.target.dialect.Dialect;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** DSL・権限・対象DB の種類を重ねた、画面から見たテーブル（REC-001）。 */
final class RecordTable {

    private final Access.RoleRef role;
    private final TableAccess access;
    private final Dialect dialect;
    private final List<RecordColumn> columns;

    /** @param access ログインしている人の、今の作業ロールで使えるもの */
    static RecordTable of(Access access, String schema, String table, Dialect dialect) {
        TableAccess found = access.table(schema, table);
        List<RecordColumn> columns = found.columns().stream()
                .map(column -> column(access, schema, column))
                .toList();
        return new RecordTable(access.role(), found, dialect, columns);
    }

    private static RecordColumn column(Access access, String schema, ColumnAccess column) {
        DslModel.Options options = column.definition().options();
        if (options == null || !options.isReference()) {
            return new RecordColumn(column, null, column.update(), column.create());
        }
        Optional<Reference> reference = Reference.of(access, schema, options);
        Denial denial = reference.isPresent() ? null : Denial.REFERENCE_NOT_READABLE;
        return new RecordColumn(
                column,
                reference.orElse(null),
                column.update() != null ? column.update() : denial,
                column.create() != null ? column.create() : denial);
    }

    private RecordTable(Access.RoleRef role, TableAccess access, Dialect dialect, List<RecordColumn> columns) {
        this.role = role;
        this.access = access;
        this.dialect = dialect;
        this.columns = columns;
    }

    String roleName() {
        return role.name();
    }

    TableAccess access() {
        return access;
    }

    Dialect dialect() {
        return dialect;
    }

    /** 監査に残す名前 */
    String name() {
        return access.schema() + "." + access.name();
    }

    /** 引用符で囲んだ、SQL に書く名前 */
    String sqlName() {
        return dialect.qualified(access.schema(), access.name());
    }

    /** 権限のある列のすべて（DSL の順） */
    List<RecordColumn> columns() {
        return columns;
    }

    Optional<RecordColumn> column(String name) {
        return columns.stream().filter(column -> column.name().equals(name)).findFirst();
    }

    /** 値を読む列 */
    List<RecordColumn> readable() {
        return columns.stream().filter(RecordColumn::readable).toList();
    }

    /** CSV の列。一覧に出す列を一覧の順に並べ、残りを DSL の順で後ろに付ける（REC-040）。 */
    List<RecordColumn> exported() {
        Stream<RecordColumn> listed = columns.stream()
                .filter(column -> column.definition().list().visible())
                .sorted(Comparator.comparing(
                        column -> column.definition().list().order(), Comparator.nullsLast(Comparator.naturalOrder())));
        return Stream.concat(listed, columns.stream())
                .filter(RecordColumn::exported)
                .distinct()
                .toList();
    }

    /** 並びの指定が無いときの並び */
    List<Sort> defaultSort() {
        return columns.stream()
                .filter(column -> column.definition().list().defaultSort() != null && RecordQuery.isComparable(column))
                .sorted(Comparator.comparing(
                        column -> column.definition().list().order(), Comparator.nullsLast(Comparator.naturalOrder())))
                .map(column ->
                        new Sort(column.name(), column.definition().list().defaultSort() == SortDirection.DESC))
                .toList();
    }

    /** 主キーで1行を指せるか */
    boolean hasKey() {
        return access.open() == null;
    }

    /** 主キーの列（キーの中の順）。{@link #hasKey} のときだけ使う */
    List<RecordColumn> primaryKey() {
        return access.primaryKey().stream()
                .map(key -> column(key.name()).orElseThrow())
                .toList();
    }
}
