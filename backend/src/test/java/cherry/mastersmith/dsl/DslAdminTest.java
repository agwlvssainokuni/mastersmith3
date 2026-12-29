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

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.audit.AuditEvent;
import cherry.mastersmith.support.ApiTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** DSL の投入・プレビュー・適用・履歴（DSL-030〜032）。 */
@TestPropertySource(properties = "ms.dsl.history-limit=3")
class DslAdminTest extends ApiTest {

    private static final String SAMPLE = DslReaderTest.resource("valid-sample.yaml");

    private String admin;

    @Autowired
    private AppliedDsl applied;

    @Autowired
    private DslService service;

    @BeforeEach
    void setUp() {
        createUser("admin@example.com", true);
        admin = tokenOf("admin@example.com");
    }

    private MvcTestResult submit(byte[] content) {
        return mvc.post()
                .uri("/api/admin/dsl/preview?source=PASTE")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .header(HttpHeaders.ACCEPT_LANGUAGE, "ja")
                .contentType("application/yaml")
                .content(content)
                .exchange();
    }

    private MvcTestResult submit(String content) {
        return submit(content.getBytes(StandardCharsets.UTF_8));
    }

    private String previewId() {
        return read(get("/api/admin/dsl", admin), "$.preview.previewId");
    }

    private MvcTestResult apply(String previewId) {
        return post("/api/admin/dsl/apply", admin, Map.of("previewId", previewId));
    }

    private void submitAndApply(String content) {
        assertThat(submit(content)).hasStatus(204);
        assertThat(apply(previewId())).hasStatus(204);
    }

    @Test
    void 置いて_確かめて_適用する() {
        assertThat(value(get("/api/admin/dsl", admin), "$.state")).isEqualTo("NOT_APPLIED");
        assertThat(get("/api/admin/dsl/preview", admin)).hasStatus(404);
        assertThat(applied.current()).isEmpty();

        assertThat(submit(SAMPLE)).hasStatus(204);
        MvcTestResult preview = get("/api/admin/dsl/preview", admin);
        assertThat(preview).hasStatusOk();
        assertThat(value(preview, "$.summary.tables")).isEqualTo(2);
        assertThat(value(preview, "$.summary.views")).isEqualTo(1);
        assertThat(value(preview, "$.summary.menus[0].items[0].items[1].table.name"))
                .isEqualTo("emp_mst");
        assertThat(value(preview, "$.summary.missingLabels[*].path"))
                .isEqualTo(List.of("schemas.sales.tables.emp_mst.columns.joined_on.label"));
        assertThat(value(preview, "$.diff[0].tables[*].change")).isEqualTo(List.of("ADDED", "ADDED", "ADDED"));
        assertThat(value(preview, "$.warnings[*].kind")).isEqualTo(List.of("TARGET_UNCONFIGURED"));

        assertThat(apply(previewId())).hasStatus(204);
        MvcTestResult status = get("/api/admin/dsl", admin);
        assertThat(value(status, "$.state")).isEqualTo("APPLIED");
        assertThat(value(status, "$.applied.appliedBy")).isEqualTo("admin");
        assertThat(value(status, "$.preview")).isNull();
        assertThat(applied.require().model().schemaName()).isEqualTo("sales");
        assertThat(audits()).endsWith("DSL_SUBMITTED:SUCCESS", "DSL_APPLIED:SUCCESS");
    }

    @Test
    void 誤りはすべて返し_前のプレビューは変わらない() {
        assertThat(submit(SAMPLE)).hasStatus(204);
        String before = previewId();

        MvcTestResult result = submit(SAMPLE.replaceFirst("primaryKey: \\[dept_code]", "primaryKey: [nope]")
                .replaceFirst("name: emp_view", "name: gone")
                .replaceFirst("order: 2", "order: 1"));
        assertThat(result).hasStatus(422);
        assertThat(value(result, "$.code")).isEqualTo("DSL_INVALID");
        assertThat(value(result, "$.errorCount")).isEqualTo(3);
        assertThat(value(result, "$.errors[1].message")).isEqualTo("テーブル「dept_mst」にカラム「nope」がありません。");
        assertThat(previewId()).isEqualTo(before);

        AuditEvent event = auditEvents().getLast();
        assertThat(event.getType() + ":" + event.getReason()).isEqualTo("DSL_REJECTED:SEMANTIC");
        assertThat(event.getDetail()).contains("\"hash\"").doesNotContain("nope");
    }

    @Test
    void 置き換わったプレビューは適用できない() {
        submitAndApply(SAMPLE);
        submit(SAMPLE + "# 1\n");
        String first = previewId();
        submit(SAMPLE + "# 2\n");
        String second = previewId();

        MvcTestResult result = apply(first);
        assertThat(result).hasStatus(409);
        assertThat(value(result, "$.code")).isEqualTo("REVISION_CHANGED");
        assertThat(previewId()).isEqualTo(second);
        assertThat(value(get("/api/admin/dsl/revisions", admin), "$.length()")).isEqualTo(1);
    }

    @Test
    void 履歴から戻し_件数の上限を超えたら古いものから消す() {
        for (int i = 1; i <= 4; i++) {
            submitAndApply(SAMPLE + "# " + i + "\n");
        }
        MvcTestResult history = get("/api/admin/dsl/revisions", admin);
        assertThat(value(history, "$.length()")).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dsl_parts", Integer.class))
                .isEqualTo(3);
        int oldest = read(history, "$[2].id");

        assertThat(post("/api/admin/dsl/revisions/" + oldest + "/restore", admin, null))
                .hasStatus(204);
        assertThat(value(get("/api/admin/dsl", admin), "$.preview.hash")).isEqualTo(value(history, "$[2].hash"));
        assertThat(apply(previewId())).hasStatus(204);
        assertThat(value(get("/api/admin/dsl/revisions", admin), "$[0].source")).isEqualTo("RESTORE");
        assertThat(post("/api/admin/dsl/revisions/" + oldest + "/restore", admin, null))
                .hasStatus(404);
    }

    @Test
    void 取り出すと_受け取ったままのバイト列が返る() {
        // 分けて持つ長さの境に、2つで1文字の文字を置く
        String content = "\uFEFF" + SAMPLE.replace("\n", "\r\n");
        content += ("# " + "x".repeat(996) + "\r\n").repeat((DslRevision.PART - content.length()) / 1_000);
        content += "#" + "x".repeat(DslRevision.PART - content.length() - 2) + "😀\r\n";
        assertThat(Character.isHighSurrogate(content.charAt(DslRevision.PART - 1)))
                .isTrue();
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        assertThat(submit(bytes)).hasStatus(204);

        MvcTestResult result = get("/api/admin/dsl/preview/download", admin);
        assertThat(result).hasStatusOk().hasContentType("application/yaml");
        assertThat(result.getResponse().getContentAsByteArray()).isEqualTo(bytes);
        assertThat(result.getResponse().getHeader("Content-Disposition")).contains("dsl-preview.yaml");
        assertThat(audits()).contains("DSL_EXPORTED:SUCCESS");
    }

    @Test
    void 差には_変わった項目の名前が出る() {
        submitAndApply(SAMPLE);
        submit(SAMPLE.replaceFirst("label: \\{ ja: 部署コード,", "label: { ja: コード,")
                .replaceFirst("defaultSort: ASC", "defaultSort: DESC"));
        MvcTestResult preview = get("/api/admin/dsl/preview", admin);
        assertThat(value(preview, "$.diff[0].change")).isEqualTo("UNCHANGED");
        assertThat(value(preview, "$.diff[0].tables[*].change"))
                .isEqualTo(List.of("CHANGED", "UNCHANGED", "UNCHANGED"));
        assertThat(value(preview, "$.diff[0].tables[0].columns[0].items"))
                .isEqualTo(List.of("label.ja", "list.defaultSort"));
    }

    @Test
    void 捨てる() {
        submit(SAMPLE);
        assertThat(delete("/api/admin/dsl/preview", admin)).hasStatus(204);
        assertThat(delete("/api/admin/dsl/preview", admin)).hasStatus(404);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dsl_parts", Integer.class))
                .isZero();
    }

    @Test
    void 読めない版を適用しているときは_適用していないものとして動く() {
        submitAndApply(SAMPLE);
        submitAndApply(SAMPLE + "# 2\n");
        // 1度も読んでいない版の本文を、読めないものに変える
        jdbc.update(
                "UPDATE dsl_parts SET content = 'version: 9' WHERE revision_id = (SELECT MAX(id) FROM dsl_revisions)");

        MvcTestResult status = get("/api/admin/dsl", admin);
        assertThat(value(status, "$.state")).isEqualTo("UNREADABLE");
        assertThat(applied.current()).isEmpty();
        assertThat(value(get("/api/admin/dsl/revisions", admin), "$.length()")).isEqualTo(2);
    }

    @Test
    void 対象DB_の設定が無ければ生成できない() {
        MvcTestResult result = post("/api/admin/dsl/preview/generate", admin, null);
        assertThat(result).hasStatus(503);
        assertThat(value(result, "$.code")).isEqualTo("TARGET_DB_NOT_CONFIGURED");
        assertThat(audits()).endsWith("DSL_GENERATED:FAILURE:TARGET_DB_NOT_CONFIGURED");
    }

    @Test
    void 書式は_ログインなしで取り出せる() {
        MvcTestResult result = get("/dsl/dsl-schema-v2.json", null);
        assertThat(result).hasStatusOk().hasContentTypeCompatibleWith("application/json");
        assertThat(body(result)).isEqualTo(DslReaderTest.resource("dsl-schema-v2.json"));
        assertThat(result.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    void 管理者でなければ使えない() {
        createUser("taro@example.com", false);
        assertThat(get("/api/admin/dsl", tokenOf("taro@example.com"))).hasStatus(403);
    }

    @Test
    void 重い処理が進んでいる間は_待たせずに断る() throws Exception {
        ReentrantLock heavy = (ReentrantLock) ReflectionTestUtils.getField(service, "heavy");
        try (var other = Executors.newSingleThreadExecutor()) {
            other.submit(heavy::lock).get();

            MvcTestResult result = submit(SAMPLE);
            assertThat(result).hasStatus(503);
            assertThat(value(result, "$.code")).isEqualTo("DSL_BUSY");

            other.submit(heavy::unlock).get();
        }
        assertThat(submit(SAMPLE)).hasStatus(204);
    }
}
