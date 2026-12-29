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

import cherry.mastersmith.auth.LoginUser;
import cherry.mastersmith.common.csv.Spool;
import cherry.mastersmith.common.web.CsvResponse;
import cherry.mastersmith.record.RecordApplyService.Applied;
import cherry.mastersmith.record.RecordApplyService.ApplyRequest;
import cherry.mastersmith.record.RecordExportService.ExportRequest;
import cherry.mastersmith.record.RecordImportService.Imported;
import cherry.mastersmith.record.ReferenceService.Filter;
import cherry.mastersmith.record.ReferenceService.LabelView;
import cherry.mastersmith.record.ReferenceService.Options;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 業務データの API。スキーマ・テーブル・列の名前と値は、URL でなく本文で受け取る（COM-001）。 */
@RestController
@RequestMapping("/api/records")
class RecordController {

    record TableRequest(String schema, String table) {}

    record SearchRequest(
            String schema,
            String table,
            List<RecordQuery.Condition> conditions,
            List<RecordQuery.Sort> sort,
            Integer page,
            Integer size) {}

    record GetRequest(String schema, String table, Map<String, String> key) {}

    record ReferenceRequest(String schema, String table, String column) {}

    record ReferenceSearchRequest(String schema, String table, String column, List<Filter> filters, Integer page) {}

    record ReferenceLabelRequest(String schema, String table, String column, String value) {}

    private final RecordService records;
    private final RecordApplyService applyService;
    private final RecordExportService exports;
    private final RecordImportService imports;
    private final ReferenceService references;

    RecordController(
            RecordService records,
            RecordApplyService applyService,
            RecordExportService exports,
            RecordImportService imports,
            ReferenceService references) {
        this.records = records;
        this.applyService = applyService;
        this.exports = exports;
        this.imports = imports;
        this.references = references;
    }

    @PostMapping("/definition")
    RecordDefinition definition(@RequestBody TableRequest body, @AuthenticationPrincipal LoginUser user) {
        return records.definition(user.id(), body.schema(), body.table());
    }

    @PostMapping("/search")
    RecordService.Page search(@RequestBody SearchRequest body, @AuthenticationPrincipal LoginUser user) {
        return records.search(
                user.id(),
                body.schema(),
                body.table(),
                new RecordQuery(body.conditions(), body.sort()),
                body.page(),
                body.size());
    }

    @PostMapping("/get")
    RecordRow get(@RequestBody GetRequest body, @AuthenticationPrincipal LoginUser user) {
        return records.get(user.id(), body.schema(), body.table(), body.key());
    }

    @PostMapping("/apply")
    Applied apply(@RequestBody ApplyRequest body, @AuthenticationPrincipal LoginUser user) {
        return applyService.apply(user.id(), body);
    }

    @PostMapping("/export")
    void export(@RequestBody ExportRequest body, @AuthenticationPrincipal LoginUser user, HttpServletResponse response)
            throws IOException {
        try (Spool spool = exports.export(user.id(), body)) {
            CsvResponse.send(spool, response);
        }
    }

    /** スキーマとテーブルの名前は、ファイルと同じ本文（multipart）で受け取る。 */
    @PostMapping("/import")
    Imported importCsv(
            @RequestParam MultipartFile file,
            @RequestParam String schema,
            @RequestParam String table,
            @RequestParam String definitionVersion,
            @AuthenticationPrincipal LoginUser user)
            throws IOException {
        return imports.read(user.id(), schema, table, definitionVersion, file.getBytes());
    }

    @PostMapping("/references/options")
    Options options(@RequestBody ReferenceRequest body, @AuthenticationPrincipal LoginUser user) {
        return references.options(user.id(), body.schema(), body.table(), body.column());
    }

    @PostMapping("/references/search")
    ReferenceService.Page searchReference(
            @RequestBody ReferenceSearchRequest body, @AuthenticationPrincipal LoginUser user) {
        return references.search(user.id(), body.schema(), body.table(), body.column(), body.filters(), body.page());
    }

    @PostMapping("/references/label")
    LabelView label(@RequestBody ReferenceLabelRequest body, @AuthenticationPrincipal LoginUser user) {
        return references.label(user.id(), body.schema(), body.table(), body.column(), body.value());
    }
}
