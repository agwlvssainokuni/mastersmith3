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

import cherry.mastersmith.dsl.DslModel.Column;
import cherry.mastersmith.dsl.DslModel.FormPart;
import cherry.mastersmith.dsl.DslModel.Format;
import cherry.mastersmith.dsl.DslModel.Label;
import cherry.mastersmith.dsl.DslModel.OptionSource;
import cherry.mastersmith.dsl.DslModel.SearchOperator;
import cherry.mastersmith.dsl.DslModel.SortDirection;
import cherry.mastersmith.dsl.DslModel.ValidationType;
import cherry.mastersmith.support.ApiTest;
import cherry.mastersmith.support.TargetServer;
import cherry.mastersmith.target.Product;
import cherry.mastersmith.target.TargetDatabase;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 対象DB の実物からの生成と、照らし合わせ（DSL-012・DSL-040・DSL-041）。 */
abstract class DslGenerationTest extends ApiTest {

    private String admin;

    @Autowired
    private AppliedDsl applied;

    @Autowired
    private TargetDatabase database;

    @BeforeEach
    void setUp() {
        createUser("admin@example.com", true);
        admin = tokenOf("admin@example.com");
    }

    private String generate() {
        assertThat(post("/api/admin/dsl/preview/generate", admin, null)).hasStatus(204);
        return read(get("/api/admin/dsl", admin), "$.preview.hash");
    }

    private void apply() {
        String previewId = read(get("/api/admin/dsl", admin), "$.preview.previewId");
        assertThat(post("/api/admin/dsl/apply", admin, Map.of("previewId", previewId)))
                .hasStatus(204);
    }

    private Column column(String table, String column) {
        return applied.require()
                .model()
                .table("sales", table)
                .orElseThrow()
                .columns()
                .get(column);
    }

    @Test
    void 生成した_DSL_は_いつも同じで_警告がなく_適用できる() {
        String first = generate();
        assertThat(generate()).isEqualTo(first);
        assertThat(value(get("/api/admin/dsl/preview", admin), "$.warnings")).isEqualTo(List.of());
        apply();

        Column code = column("customers", "code");
        assertThat(code.label()).isEqualTo(new Label("取引先コード", "code"));
        assertThat(code.formPart()).isEqualTo(FormPart.TEXT);
        assertThat(code.search().operator()).isEqualTo(SearchOperator.EQUALS);
        assertThat(code.list().defaultSort()).isEqualTo(SortDirection.ASC);
        assertThat(code.validation(ValidationType.REQUIRED)).isPresent();
        assertThat(code.validation(ValidationType.MAX_LENGTH).orElseThrow().number())
                .isEqualByComparingTo("10");

        Column customer = column("orders", "customer_code");
        assertThat(customer.formPart()).isEqualTo(FormPart.SELECT);
        assertThat(customer.options().source()).isEqualTo(OptionSource.REFERENCE);
        assertThat(customer.options().valueColumn()).isEqualTo("code");
        // 自動採番と既定値のある列は、必須にしない
        assertThat(column("orders", "id").validation(ValidationType.REQUIRED)).isEmpty();
        assertThat(column("orders", "status").validation(ValidationType.REQUIRED))
                .isEmpty();
        assertThat(column("orders", "note").formPart()).isEqualTo(FormPart.TEXTAREA);
        assertThat(column("typed", "flag").formPart()).isEqualTo(FormPart.CHECKBOX);
        assertThat(column("typed", "dec").list().format()).isEqualTo(Format.NUMBER_GROUPED);
        // MariaDB の JSON は、LONGTEXT の別名
        assertThat(column("typed", "js").detail().visible()).isEqualTo(database.product() == Product.MARIADB);
        // 2列以上の外部キーは、選択肢にしない
        assertThat(column("item_notes", "ord").options()).isNull();
    }

    @Test
    void 対象DB_との違いは_警告にする() {
        generate();
        byte[] content =
                get("/api/admin/dsl/preview/download", admin).getResponse().getContentAsByteArray();
        String changed = new String(content, StandardCharsets.UTF_8)
                .replaceFirst("name: varchar, length: 10,", "name: VARCHAR, length: 11,")
                .replaceFirst("(?m)^          city:$", "          town:")
                .replace("no_key", "gone");
        assertThat(mvc.post()
                        .uri("/api/admin/dsl/preview?source=UPLOAD")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType("application/yaml")
                        .content(changed)
                        .exchange())
                .hasStatus(204);

        MvcTestResult preview = get("/api/admin/dsl/preview", admin);
        assertThat(value(preview, "$.warnings[*].kind"))
                .isEqualTo(List.of("TYPE_MISMATCH", "COLUMN_MISSING", "TABLE_MISSING"));
        assertThat(this.<String>read(preview, "$.warnings[0].message"))
                .contains("customers.code", "VARCHAR(11)", "varchar(10)");
    }

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UsePostgreSql.class)
    static class PostgreSqlTest extends DslGenerationTest {}

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMySql.class)
    static class MySqlTest extends DslGenerationTest {}

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMariaDb.class)
    static class MariaDbTest extends DslGenerationTest {}
}
