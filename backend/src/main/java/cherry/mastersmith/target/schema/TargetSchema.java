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
package cherry.mastersmith.target.schema;

import java.util.List;
import java.util.Optional;

/** 対象DB から読んだ、スキーマ1つの構造。DSL の生成（DSL-040）と、照らし合わせ（DSL-012）に使う。 */
public record TargetSchema(String name, List<TargetTable> tables) {

    public Optional<TargetTable> table(String tableName) {
        return tables.stream().filter(table -> table.name().equals(tableName)).findFirst();
    }

    /** @param comment DB のコメント。無ければ null @param primaryKey 主キーの列（キーの中の順） */
    public record TargetTable(
            String name,
            boolean view,
            String comment,
            List<TargetColumn> columns,
            List<String> primaryKey,
            List<TargetForeignKey> foreignKeys) {

        public Optional<TargetColumn> column(String columnName) {
            return columns.stream()
                    .filter(column -> column.name().equals(columnName))
                    .findFirst();
        }
    }

    /**
     * @param type 型の名前。符号なしの整数は {@code int unsigned} の形
     * @param length 文字の長さ。制限が無いか、整数に収まらなければ null
     * @param precision 数の桁。日時では、秒の小数の桁
     * @param usualPrecision 日時の列で、秒の小数の桁が DB の既定と同じか
     * @param filledByDatabase 値を書かなくても、既定値・自動採番・計算で DB が決めるか
     * @param singleBoolean {@code tinyint(1)} か（MySQL・MariaDB）
     */
    public record TargetColumn(
            String name,
            String type,
            Integer length,
            Integer precision,
            boolean usualPrecision,
            Integer scale,
            boolean nullable,
            boolean filledByDatabase,
            boolean singleBoolean,
            String comment) {}

    public record TargetForeignKey(List<String> columns, String referencedTable, List<String> referencedColumns) {}
}
