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
import cherry.mastersmith.common.config.AppProperties;
import cherry.mastersmith.common.csv.CsvReader;
import cherry.mastersmith.common.csv.CsvReader.MalformedCsvException;
import cherry.mastersmith.common.csv.CsvReader.Row;
import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.error.ErrorCode;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.record.CsvChanges.Planned;
import cherry.mastersmith.record.CsvChanges.Problem;
import cherry.mastersmith.target.TargetDatabase;
import cherry.mastersmith.target.TargetErrors;
import java.nio.charset.CharacterCodingException;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** CSV を調べて、未反映の変更として返す（REC-041）。対象DB は変えない。 */
@Service
class RecordImportService {

    /** @param row 今の行 @param values 変える列だけの値 */
    record Changed(RecordRow row, Map<String, String> values) {}

    /** @param added 作る行の値 @param unchanged 値が今と同じだった行の数 */
    record Imported(List<Map<String, String>> added, List<Changed> changed, int unchanged) {}

    private static final int MAX_PROBLEMS = 1_000;

    private final RecordTables tables;
    private final TargetDatabase database;
    private final BulkReads bulkReads;
    private final AppProperties properties;

    RecordImportService(RecordTables tables, TargetDatabase database, BulkReads bulkReads, AppProperties properties) {
        this.tables = tables;
        this.database = database;
        this.bulkReads = bulkReads;
        this.properties = properties;
    }

    Imported read(long userId, String schema, String tableName, String definitionVersion, byte[] content) {
        RecordTable table = tables.require(userId, schema, tableName);
        if (content.length > properties.csv().maxImportSize().toBytes()) {
            throw new ApiException(ErrorCode.PAYLOAD_TOO_LARGE);
        }
        if (!RecordDefinition.of(table).version().equals(definitionVersion)) {
            throw new ApiException(ErrorCode.REVISION_CHANGED);
        }
        if (!table.hasKey()) {
            throw ApiException.conflict("CSV_NEEDS_KEY");
        }
        CsvChanges changes = parse(table, content);
        try {
            database.read(connection -> {
                changes.compare(database, connection);
                return null;
            });
        } catch (SQLException e) {
            throw TargetErrors.of(e);
        }
        throwIfInvalid(changes.problems());
        List<Planned> planned = changes.planned();
        int max = properties.records().maxChanges();
        if (planned.size() > max) {
            throw RecordExportService.tooMany("TOO_MANY_CHANGES", planned.size(), max);
        }
        List<Changed> changed = planned.stream()
                .filter(plan -> plan.base() != null)
                .map(plan -> new Changed(plan.base().shortened(), plan.change().values()))
                .toList();
        bulkReads.check(userId, table.name(), changed.size());
        return new Imported(
                planned.stream()
                        .filter(plan -> plan.base() == null)
                        .map(plan -> plan.change().values())
                        .toList(),
                changed,
                changes.unchanged());
    }

    private CsvChanges parse(RecordTable table, byte[] content) {
        CsvChanges changes = new CsvChanges(table);
        try {
            CsvReader reader = new CsvReader(CsvReader.decode(content));
            Row header = reader.next();
            if (header == null) {
                throw invalid(List.of(new Problem("", 1, FieldError.REQUIRED)));
            }
            changes.header(header);
            // 列の対応が決まらなければ、値の行は読めない
            throwIfInvalid(changes.problems());
            int max = properties.csv().maxExportRows();
            for (Row row = reader.next(); row != null; row = reader.next()) {
                changes.line(row);
                if (changes.lineCount() > max) {
                    throw RecordExportService.tooMany("TOO_MANY_ROWS", changes.lineCount(), max);
                }
            }
            return changes;
        } catch (CharacterCodingException _) {
            throw invalid(List.of(new Problem("", null, FieldError.INVALID_CHARACTER)));
        } catch (MalformedCsvException e) {
            throw invalid(List.of(new Problem("", e.row(), FieldError.MALFORMED)));
        }
    }

    private static void throwIfInvalid(List<Problem> problems) {
        if (!problems.isEmpty()) {
            throw invalid(problems);
        }
    }

    private static ApiException invalid(List<Problem> problems) {
        List<Problem> first = problems.stream()
                .sorted(Comparator.comparing(Problem::line, Comparator.nullsFirst(Comparator.naturalOrder())))
                .limit(MAX_PROBLEMS)
                .toList();
        return new ApiException(
                ErrorCode.VALIDATION_FAILED, List.of(), Map.of("errors", first, "errorCount", problems.size()), null);
    }
}
