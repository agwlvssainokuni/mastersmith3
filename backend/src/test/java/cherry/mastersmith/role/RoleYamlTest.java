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
package cherry.mastersmith.role;

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.support.ApiTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 権限の YAML（ROL-040・ROL-041）。 */
class RoleYamlTest extends ApiTest {

    private static final String ROLES = "/api/admin/roles";

    private static final String YAML = """
            version: 1
            roles:
              営業:
                schemas:
                  sales:
                    main: READ
                    create: false
                    tables:
                      dept_mst:
                        main: FULL
                        delete: true
                        columns:
                          dept_code: NONE
              'true': {}
            """;

    private String admin;

    @BeforeEach
    void setUp() {
        createUser("admin@example.com", true);
        admin = tokenOf("admin@example.com");
        applyDsl(admin, resource("/dsl/valid-sample.yaml"));
    }

    private MvcTestResult preview(String yaml) {
        return upload(ROLES + "/import/preview", admin, yaml);
    }

    private MvcTestResult replace(String yaml, Object revision) {
        return upload(ROLES + "/import?revision=" + revision, admin, yaml);
    }

    private void load(String yaml) {
        assertThat(replace(yaml, value(preview(yaml), "$.revision"))).hasStatus(204);
    }

    private Integer count() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM role_permissions", Integer.class);
    }

    @Test
    void 調べるだけでは変わらず_実行すると置き換わり_出力は同じ内容になる() {
        MvcTestResult preview = preview(YAML);
        assertThat(preview).hasStatusOk();
        assertThat(List.of(value(preview, "$.created"), value(preview, "$.added"), value(preview, "$.warningCount")))
                .isEqualTo(List.of(2, 3, 0));
        assertThat(value(preview, "$.roles[*].name")).isEqualTo(List.of("営業", "true"));
        assertThat(count()).isZero();
        assertThat(body(get(ROLES, admin))).isEqualTo("[]");

        assertThat(replace(YAML, value(preview, "$.revision"))).hasStatus(204);
        assertThat(count()).isEqualTo(3);
        MvcTestResult exported = get(ROLES + "/export", admin);
        assertThat(exported.getResponse().getContentType()).startsWith("application/yaml");
        assertThat(body(exported)).isEqualTo(YAML);
        assertThat(audits()).endsWith("ROLES_IMPORTED:SUCCESS", "ROLES_EXPORTED:SUCCESS");

        MvcTestResult again = preview(body(exported));
        assertThat(List.of(value(again, "$.added"), value(again, "$.changed"), value(again, "$.removed")))
                .containsOnly(0);
    }

    @Test
    void mastersmith2_の_YAML_をそのまま読める() {
        MvcTestResult preview = preview(resource("/role/internal-db-roles.yaml"));
        assertThat(preview).hasStatusOk();
        assertThat(value(preview, "$.roles[0].name")).isEqualTo("内部DB の管理");
        // 適用中の DSL に無い対象は、警告だけにして取り込む
        assertThat(value(preview, "$.warningCount")).isEqualTo(value(preview, "$.added"));
        assertThat(value(preview, "$.warnings[0].scope")).isEqualTo("public");
        load(resource("/role/internal-db-roles.yaml"));
        assertThat(value(get(ROLES + "/orphans", admin), "$.length()")).isEqualTo(count());
    }

    @Test
    void 名前の大文字と小文字を区別せずに照らし_ファイルに無いロールは変えない() {
        load("version: 1\nroles:\n  Sales:\n    schemas:\n      sales: {main: READ, create: true}\n  経理: {}\n");
        String next =
                "version: 1\nroles:\n  SALES:\n    schemas:\n      sales: {main: FULL, tables: {emp_mst: {main: NONE}}}\n";

        MvcTestResult preview = preview(next);
        assertThat(value(preview, "$.roles[*].name")).isEqualTo(List.of("Sales"));
        assertThat(value(preview, "$.roles[0].action")).isEqualTo("REPLACE");
        assertThat(value(preview, "$.roles[0].changes[*].kind")).isEqualTo(List.of("CHANGED", "ADDED"));
        assertThat(value(preview, "$.roles[0].changes[0].before.create")).isEqualTo(true);
        assertThat(value(preview, "$.roles[0].changes[0].after.create")).isNull();
        assertThat(value(preview, "$.untouched")).isEqualTo(List.of("経理"));
        replace(next, value(preview, "$.revision"));
        assertThat(value(get(ROLES, admin), "$[*].name")).isEqualTo(List.of("Sales", "経理"));
        assertThat(auditEvents().getLast().getDetail()).contains("\"changed\":1", "\"scope\":\"sales\"");
    }

    @Test
    void 誤りはすべての場所と理由を返し_何も変えない() {
        load(YAML);
        MvcTestResult result = preview("""
                version: 1
                roles:
                  営業:
                    schemas:
                      sales:
                        main: WRITE
                        create: 1
                        tables:
                          emp_mst:
                            columns:
                              emp_code: {main: READ, create: true}
                              emp_name: read
                  Sales: {}
                  " SALES": {}
                  "": {}
                  経理: {users: []}
                extra: 1
                """);
        assertThat(result).hasStatus(400);
        assertThat(this.<List<Map<String, Object>>>read(result, "$.errors").stream()
                        .map(error -> error.get("location") + " " + error.get("line") + " " + error.get("reason")))
                .containsExactly(
                        "roles.営業.schemas.sales.main 6 INVALID_VALUE",
                        "roles.営業.schemas.sales.create 7 INVALID_VALUE",
                        "roles.営業.schemas.sales.tables.emp_mst.columns.emp_code 11 NOT_ALLOWED",
                        "roles.営業.schemas.sales.tables.emp_mst.columns.emp_name 12 INVALID_VALUE",
                        "roles. SALES 14 DUPLICATE",
                        "roles. 15 REQUIRED",
                        "roles.経理.users 16 UNKNOWN_FIELD",
                        "extra 17 UNKNOWN_FIELD");
        assertThat(count()).isEqualTo(3);

        for (String yaml : List.of(
                "version: 2\nroles: {}",
                "version: 1",
                "roles: {}",
                "version: 1\nroles: []",
                "version: !!int 1\nroles: {}",
                "version: 1\nroles: {a: &x {}, b: *x}",
                "version: 1\nroles: {a: {}, a: {}}",
                "version: [",
                "")) {
            assertThat(preview(yaml)).as(yaml).hasStatus(400);
        }
    }

    @Test
    void 確かめた後に変わっていたら_実行しない() {
        load(YAML);
        String next = YAML.replace("main: READ", "main: NONE");
        Object revision = value(preview(next), "$.revision");
        // 違うファイル
        assertThat(replace(YAML, revision)).hasStatus(409);
        // 権限の変更
        int role = read(get(ROLES, admin), "$[0].id");
        put(
                ROLES + "/" + role + "/permissions",
                admin,
                Map.of("scopes", List.of(Map.of("schema", "sales")), "field", "MAIN", "value", "FULL"));
        MvcTestResult result = replace(next, revision);
        assertThat(result).hasStatus(409);
        assertThat(value(result, "$.code")).isEqualTo("REVISION_CHANGED");
        // DSL の適用
        revision = value(preview(next), "$.revision");
        applyDsl(admin, resource("/dsl/valid-sample.yaml") + "# 2\n");
        assertThat(replace(next, revision)).hasStatus(409);
        assertThat(body(get(ROLES + "/export", admin))).isEqualTo(YAML.replace("main: READ", "main: FULL"));
        assertThat(audits()).contains("ROLES_IMPORTED:FAILURE:REVISION_CHANGED");
    }

    @Test
    void 大きすぎるファイルは_読まずに断る() {
        MvcTestResult result = preview("version: 1\n# " + "x".repeat(5 * 1024 * 1024));

        assertThat(result).hasStatus(413);
        assertThat(value(result, "$.code")).isEqualTo("PAYLOAD_TOO_LARGE");
    }
}
