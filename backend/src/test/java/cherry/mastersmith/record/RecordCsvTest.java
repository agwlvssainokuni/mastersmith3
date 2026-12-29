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

import static org.assertj.core.api.Assertions.assertThat;

import cherry.mastersmith.support.TargetServer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** CSV の出力と取込（REC-040・REC-041）。 */
abstract class RecordCsvTest extends RecordTest {

    private MvcTestResult exportCsv(String table, Map<String, ?> options) {
        return records("export", table, options);
    }

    byte[] exported(String table) {
        return exportCsv(table, Map.of()).getResponse().getContentAsByteArray();
    }

    MvcTestResult importCsv(String table, String content) {
        return importCsv(table, content.getBytes(StandardCharsets.UTF_8));
    }

    MvcTestResult importCsv(String table, byte[] content) {
        return importCsv(table, content, read(definition(table), "$.version"));
    }

    private MvcTestResult importCsv(String table, byte[] content, String version) {
        return upload(
                "/api/records/import",
                user,
                content,
                Map.of("schema", "sales", "table", table, "definitionVersion", version));
    }

    void assertImported(MvcTestResult result, int added, int changed, int unchanged) {
        assertThat(result).as(body(result)).hasStatusOk();
        assertThat(List.of(
                        value(result, "$.added.length()"),
                        value(result, "$.changed.length()"),
                        value(result, "$.unchanged")))
                .isEqualTo(List.of(added, changed, unchanged));
    }

    private List<String> csvErrors(MvcTestResult result) {
        assertThat(result).as(body(result)).hasStatus(400);
        return this.<List<Map<String, Object>>>read(result, "$.errors").stream()
                .map(e -> e.get("line") + " " + e.get("location") + " " + e.get("reason"))
                .toList();
    }

    @Test
    void 絞り込んだ全件を出力できる() {
        useDsl(dsl -> {
            // 一覧の順、続いて DSL の順
            at(column(dsl, "orders", "amount"), "list").put("order", 1);
            at(column(dsl, "orders", "id"), "list").put("order", 4);
            column(dsl, "orders", "status").put("formPart", "password");
        });
        grant("MAIN", "READ", "sales");
        grant("MAIN", "NONE", "sales", "orders", "customer_code");
        Map<String, Object> options = new HashMap<>(condition("amount", "GT", "100"));
        options.put("sort", List.of(Map.of("column", "amount", "descending", true)));

        MvcTestResult result = exportCsv("orders", options);

        assertThat(result).as(body(result)).hasStatusOk().hasContentType("text/csv;charset=UTF-8");
        assertThat(body(result).lines().toList())
                .hasSize(3)
                .first()
                .asString()
                .startsWith("\uFEFFamount,")
                .contains("id", "order", "note")
                .doesNotContain("status", "customer_code");
        assertThat(body(result)).contains("1200.50,", "\"\"").endsWith("\r\n");
        assertThat(audits().getLast()).isEqualTo("RECORDS_EXPORTED:SUCCESS");
        assertThat(auditEvents().getLast().getDetail()).contains("\"rows\":2", "\"role\":\"販売\"");
        assertThat(exportCsv("orders", condition("customer_code", "EQ", "C001")))
                .hasStatus(400);
        assertThat(audits().getLast()).isEqualTo("RECORDS_EXPORTED:FAILURE:VALIDATION_FAILED");
    }

    @Test
    void どの型も_出力してそのまま取り込むと_変更は無い() {
        useDsl(dsl -> at(column(dsl, "typed", "uid"), "detail").put("visible", true));
        grant("MAIN", "FULL", "sales");
        for (String table : List.of("typed", "orders", "商品マスタ", "Mixed `Case")) {
            MvcTestResult result = importCsv(table, exported(table));

            assertThat(result).as(table + " " + body(result)).hasStatusOk();
            assertThat(value(result, "$.changed")).as(table).isEqualTo(List.of());
            assertThat(value(result, "$.added")).as(table).isEqualTo(List.of());
            assertThat((Integer) read(result, "$.unchanged")).isPositive();
        }
        // 権限が見るだけでも、値が同じなら断らない
        grant("MAIN", "READ", "sales", "orders");
        assertImported(importCsv("orders", exported("orders")), 0, 0, 3);
        assertThat(csvErrors(importCsv("orders", "id,amount\n1,500\n2,7"))).containsExactly("3 amount NOT_ALLOWED");
    }

    @Test
    void 違うところだけが_変更と追加になり_そのまま反映できる() {
        createFamily();
        useDsl();
        grantAll();
        MvcTestResult result = importCsv("e_child", """
                qty,id,email,parent,amount
                1,1,a@x,P1,
                5,2,,P1,"12.5"
                ,,"c,""x""\n2行目",P2
                8,99,,P2,3
                """);

        assertImported(result, 2, 1, 1);
        assertThat(value(result, "$.changed[0].row.key.id")).isEqualTo("2");
        Map<String, String> changed = new HashMap<>(Map.of("qty", "5", "amount", "12.5"));
        changed.put("email", null);
        assertThat(value(result, "$.changed[0].values")).isEqualTo(changed);
        // 書いていない欄は、NULL にできれば NULL、できなければ既定値に任せる
        Map<String, String> added = new HashMap<>(Map.of("email", "c,\"x\"\n2行目", "parent", "P2"));
        added.put("amount", null);
        assertThat(value(result, "$.added[0]")).isEqualTo(added);
        assertThat(childCount()).isEqualTo("2");

        List<Map<String, Object>> changes = new ArrayList<>();
        for (Map<String, Object> change : this.<List<Map<String, Object>>>read(result, "$.changed")) {
            Map<?, ?> row = (Map<?, ?>) change.get("row");
            changes.add(Map.of(
                    "operation", "UPDATE",
                    "key", row.get("key"),
                    "rowVersion", row.get("rowVersion"),
                    "values", change.get("values")));
        }
        for (Map<String, String> values : this.<List<Map<String, String>>>read(result, "$.added")) {
            changes.add(create(values));
        }
        MvcTestResult applied = apply("e_child", changes);
        assertThat(applied).as(body(applied)).hasStatusOk();
        assertThat(child("amount", "2")).isEqualTo("12.50");
        assertThat(child("qty", "3")).isEqualTo("7");
        assertThat(child("qty", "99")).isEqualTo("8");
    }

    @Test
    void 誤りは_行と列を付けてすべて返す() {
        createFamily();
        useDsl();
        grantAll();
        assertThat(csvErrors(importCsv(
                        "e_child", "id,parent,qty,amount\n1,P1,x,1\n1,P1,1,1\nあ,P1,1,1\n2,,1,1.234\n2,P1,1,1,余り\n")))
                .containsExactlyInAnyOrder(
                        "2 qty INVALID_VALUE",
                        "3 id DUPLICATE",
                        "4 id INVALID_VALUE",
                        "5 parent REQUIRED",
                        "5 amount TOO_MANY_DIGITS",
                        "6  MALFORMED");
        // 主キーに誤りがある行でも、ほかの列の誤りを一緒に知らせる
        assertThat(csvErrors(importCsv("e_child", "id,parent,qty\nあ,P1,x\n1,P1,1\n1,P1,y\n")))
                .containsExactly("2 id INVALID_VALUE", "2 qty INVALID_VALUE", "4 id DUPLICATE", "4 qty INVALID_VALUE");
        assertThat(csvErrors(importCsv("e_child", "id,salary,qty,qty\n")))
                .containsExactly("1 salary UNKNOWN_FIELD", "1 qty DUPLICATE");
        assertThat(csvErrors(importCsv("order_items", "order_id,quantity\n1,1\n")))
                .containsExactly("1 line_no REQUIRED");
        assertThat(csvErrors(importCsv("e_child", ""))).containsExactly("1  REQUIRED");
        assertThat(csvErrors(importCsv("e_child", "id\n\"1"))).containsExactly("2  MALFORMED");
        // 主キーの列が無ければ、すべて追加
        assertImported(importCsv("e_child", "parent\nP1\nP2\n"), 2, 0, 0);
        assertThat(csvErrors(importCsv("e_parent", "name\n親\n"))).containsExactly("2 code REQUIRED");
        grant("CREATE", "DENY", "sales");
        assertThat(csvErrors(importCsv("e_child", "id,qty\n1,1\n77,1\n"))).containsExactly("3  CANNOT_CREATE");
        assertThat(value(importCsv("no_key", "a,b\n1,a\n"), "$.reason")).isEqualTo("CSV_NEEDS_KEY");
        assertThat(value(importCsv("e_child", new byte[] {'i', 'd'}, "old"), "$.code"))
                .isEqualTo("REVISION_CHANGED");
    }

    @Test
    void 表計算ソフトが書き換えた形も読める() {
        useDsl();
        grant("MAIN", "FULL", "sales");
        MvcTestResult same = importCsv(
                "typed",
                "id,d,t,flag,dec,dt\r\n1,2026/12/27,9:30:00,TRUE,123456789012345.12345,2026/12/27 9:30:00.123456\r\n2\r\n"
                        .getBytes(Charset.forName("windows-31j")));
        assertImported(same, 0, 0, 2);

        MvcTestResult result = importCsv(
                "typed", "id,d,t,flag,dt,dtz\n2,2026/1/5,9:05,FALSE,2026/1/5 9:05,2026-01-05T09:05:00+09:00\n");

        assertThat(value(result, "$.changed[0].values"))
                .isEqualTo(Map.of(
                        "d", "2026-01-05",
                        "t", "09:05:00",
                        "flag", "false",
                        "dt", "2026-01-05T09:05:00",
                        "dtz", "2026-01-05T00:05:00Z"));
        // 空の文字は、表計算ソフトで開くと "" の区別が消える
        assertImported(importCsv("orders", "id,note\n1,\n2,\n3,午前中\n"), 0, 0, 3);
        assertThat(value(importCsv("orders", "id,note\n1,\"\"\n"), "$.changed[0].values"))
                .isEqualTo(Map.of("note", ""));
    }

    @Test
    void 固定長の文字の主キーでも_行を見つけて変えられる() {
        createTables(
                List.of("e_char"),
                "CREATE TABLE \"sales\".\"e_char\" (\"code\" CHAR(5) NOT NULL PRIMARY KEY, \"name\" VARCHAR(20))",
                "INSERT INTO \"sales\".\"e_char\" VALUES ('AB', '前')");
        useDsl();
        grantAll();
        assertImported(importCsv("e_char", exported("e_char")), 0, 0, 1);
        MvcTestResult result = importCsv("e_char", "code,name\nAB,後\n");
        assertImported(result, 0, 1, 0);

        Map<String, String> key = read(result, "$.changed[0].row.key");
        MvcTestResult applied = apply("e_char", List.of(change("UPDATE", "e_char", key, Map.of("name", "後"))));

        assertThat(applied).as(body(applied)).hasStatusOk();
        assertThat(target.queryString("SELECT \"name\" FROM \"sales\".\"e_char\""))
                .isEqualTo("後");
    }

    @Test
    void 行の数の上限を超えたら_件数を示して断る() {
        String values = IntStream.rangeClosed(1, 1000)
                .mapToObj(i -> "(" + i + ", '名前" + i + "')")
                .collect(Collectors.joining(", "));
        createTables(
                List.of("e_rows"),
                "CREATE TABLE \"sales\".\"e_rows\" (\"id\" INT NOT NULL PRIMARY KEY, \"name\" VARCHAR(20))",
                "INSERT INTO \"sales\".\"e_rows\" VALUES " + values);
        useDsl();
        grantAll();
        MvcTestResult all = exportCsv("e_rows", Map.of());
        assertThat(all).hasStatusOk();
        assertThat(body(all).lines()).hasSize(1001).endsWith("1000,名前1000");
        assertImported(importCsv("e_rows", all.getResponse().getContentAsByteArray()), 0, 0, 1000);
        MvcTestResult tooManyChanges = importCsv("e_rows", body(all).replace("名前", "別"));
        assertThat(tooManyChanges).hasStatus(409);
        assertThat(value(tooManyChanges, "$.reason")).isEqualTo("TOO_MANY_CHANGES");
        assertThat(value(tooManyChanges, "$.count")).isEqualTo(1000);
        assertThat(value(tooManyChanges, "$.max")).isEqualTo(100);
        assertThat(value(importCsv("e_rows", body(all) + "1001,x"), "$.reason")).isEqualTo("TOO_MANY_ROWS");

        target.execute("INSERT INTO \"sales\".\"e_rows\" VALUES (1001, '名前1001')");
        MvcTestResult tooMany = exportCsv("e_rows", Map.of());

        assertThat(tooMany).hasStatus(409);
        assertThat(value(tooMany, "$.reason")).isEqualTo("TOO_MANY_ROWS");
        assertThat(value(tooMany, "$.count")).isEqualTo(1001);
        assertThat(audits().getLast()).isEqualTo("RECORDS_EXPORTED:FAILURE:CONFLICT");
        assertThat(exportCsv("e_rows", condition("id", "GT", "5"))).hasStatusOk();
    }

    @Test
    void 数式として動く文字に_印を付けて出力できる() {
        createFamily();
        useDsl();
        grantAll();
        target.execute("UPDATE \"sales\".\"e_child\" SET \"email\" = '=1+1', \"amount\" = -5 WHERE \"id\" = 1");
        Map<String, Object> one = condition("id", "EQ", "1");
        Map<String, Object> guarded = new HashMap<>(one);
        guarded.put("guardFormulas", true);

        assertThat(body(exportCsv("e_child", one))).contains("1,P1,=1+1,1,-5.00");
        assertThat(body(exportCsv("e_child", guarded))).contains("1,P1,'=1+1,1,-5.00");
    }

    @Test
    void 大きすぎる_CSV_は_読まずに断る() {
        useDsl();
        grantAll();

        MvcTestResult result = importCsv("orders", "id\r\n" + "1\r\n".repeat(2 * 1024 * 1024));

        assertThat(result).hasStatus(413);
        assertThat(value(result, "$.code")).isEqualTo("PAYLOAD_TOO_LARGE");
    }

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UsePostgreSql.class)
    static class PostgreSqlTest extends RecordCsvTest {

        @Test
        void 入力できない型の主キーでも_行を見つけて変えられる() {
            target.execute("DROP TABLE IF EXISTS \"sales\".\"e_level\"", "DROP TYPE IF EXISTS \"sales\".\"level\"");
            createTables(
                    List.of("e_level"),
                    "CREATE TYPE \"sales\".\"level\" AS ENUM ('low', 'high')",
                    "CREATE TABLE \"sales\".\"e_level\" (\"level\" \"sales\".\"level\" PRIMARY KEY, \"opens\" TIMETZ)",
                    "INSERT INTO \"sales\".\"e_level\" VALUES ('low', '09:30:00+09')",
                    "INSERT INTO \"sales\".\"e_level\" VALUES ('high', NULL)");
            useDsl();
            grantAll();
            assertImported(importCsv("e_level", exported("e_level")), 0, 0, 2);

            MvcTestResult result = importCsv("e_level", "level,opens\nlow,09:30\nhigh,\n");

            assertImported(result, 0, 1, 1);
            assertThat(value(result, "$.changed[0].values.opens")).isEqualTo("09:30:00+00:00");
            // 型に無い値は、対象DB が読めない
            assertThat(importCsv("e_level", "level,opens\nmiddle,09:30\n")).hasStatus(400);
        }
    }

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMySql.class)
    static class MySqlTest extends RecordCsvTest {}

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMariaDb.class)
    static class MariaDbTest extends RecordCsvTest {}
}
