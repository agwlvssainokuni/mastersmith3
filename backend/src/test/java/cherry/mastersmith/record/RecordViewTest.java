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
import cherry.mastersmith.target.Product;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 定義・一覧・絞り込み・詳細・参照（REC-001〜011・REC-030〜033）。 */
abstract class RecordViewTest extends RecordTest {

    @Autowired
    private MeterRegistry meters;

    private List<String> ids(Map<String, ?> options) {
        MvcTestResult result = search("orders", options);
        assertThat(result).as(body(result)).hasStatusOk();
        return read(result, "$.items[*].key.id");
    }

    private static Map<String, Object> sort(String column, boolean descending) {
        return Map.of("sort", List.of(Map.of("column", column, "descending", descending)));
    }

    // ---- 定義（REC-001）

    @Test
    void 定義は_DSL_と権限を重ねたもの() {
        useDsl();
        assertThat(definition("orders")).hasStatus(404);
        grant("MAIN", "FULL", "sales", "orders");
        grant("MAIN", "READ", "sales", "orders", "amount");
        grant("MAIN", "NONE", "sales", "orders", "note");

        MvcTestResult orders = definition("orders");

        assertThat(orders).as(body(orders)).hasStatusOk();
        assertThat(value(orders, "$.columns[*].name"))
                .isEqualTo(List.of("id", "status", "customer_code", "amount", "order"));
        assertThat(value(orders, "$.columns[*].update"))
                .isEqualTo(Arrays.asList("PRIMARY_KEY", null, "REFERENCE_NOT_READABLE", "NO_PERMISSION", null));
        assertThat(value(orders, "$.create")).isEqualTo("NO_PERMISSION");
        assertThat(value(orders, "$.update")).isNull();
        assertThat(value(orders, "$.open")).isNull();
        assertThat(value(orders, "$.columns[1].maxLength")).isEqualTo(20);
        assertThat(value(orders, "$.columns[3].scale")).isEqualTo(2);
        assertThat(value(orders, "$.columns[0].list.sortable")).isEqualTo(true);
        assertThat(value(orders, "$.defaultSort[0].column")).isEqualTo("id");
        assertThat(this.<List<String>>read(orders, "$.columns[3].operators")).contains("BETWEEN", "NE");

        String version = read(orders, "$.version");
        assertThat(value(definition("orders"), "$.version")).isEqualTo(version);
        grant("CREATE", "ALLOW", "sales", "orders");
        assertThat(value(definition("orders"), "$.create")).isNull();
        assertThat(value(definition("orders"), "$.version")).isNotEqualTo(version);

        // 主キーの無いテーブルは、一覧は見えるが、1行を開けない
        grant("MAIN", "FULL", "sales", "no_key");
        assertThat(value(definition("no_key"), "$.open")).isEqualTo("NO_PRIMARY_KEY");
        MvcTestResult rows = search("no_key", Map.of());
        assertThat(value(rows, "$.items[0].key")).isNull();
        assertThat(value(rows, "$.items[0].values")).isEqualTo(Map.of("a", "1", "b", "a"));
        assertThat(getRow("no_key", Map.of("a", "1"))).hasStatus(404);
        // 見えないスキーマと、無いテーブルは、同じ答え
        assertThat(records("definition", "staff", Map.of("schema", "hr"))).hasStatus(404);
        assertThat(definition("no_such")).hasStatus(404);
        assertThat(post("/api/records/definition", admin, Map.of("schema", "sales", "table", "orders")))
                .hasStatus(404);
    }

    @Test
    void 隠した列とパスワードの列の値は_返さない() {
        useDsl(dsl -> {
            column(dsl, "orders", "status").put("formPart", "password");
            Map<String, Object> amount = column(dsl, "orders", "amount");
            at(amount, "list").put("visible", false);
            at(amount, "detail").put("visible", false);
        });
        grantAll();

        MvcTestResult definition = definition("orders");
        assertThat(value(definition, "$.columns[1].secret")).isEqualTo(true);
        assertThat(value(definition, "$.columns[1].operators")).isEqualTo(List.of());
        assertThat(value(definition, "$.columns[1].search")).isNull();
        assertThat(value(definition, "$.columns[1].update")).isNull();
        assertThat(value(definition, "$.columns[3].shown")).isEqualTo(false);
        for (MvcTestResult result : List.of(search("orders", Map.of()), getRow("orders", Map.of("id", "1")))) {
            assertThat(result).hasStatusOk();
            assertThat(body(result)).doesNotContain("NEW", "status", "amount", "500");
        }
        assertThat(search("orders", condition("status", "EQ", "NEW"))).hasStatus(400);
        assertThat(search("orders", sort("status", false))).hasStatus(400);
        // 隠した列も、条件には使える
        assertThat(ids(condition("amount", "GT", "100"))).isEqualTo(List.of("1", "2"));

        // 詳細に出さなくても、書いた後の版は変わる
        assertThat(apply("orders", List.of(change("UPDATE", "orders", Map.of("id", "1"), Map.of("status", "NEW")))))
                .hasStatusOk();
    }

    // ---- 一覧（REC-002）

    @Test
    void 並べ替えとページ送りができる() {
        useDsl(dsl -> {
            at(column(dsl, "orders", "note"), "list").put("sortable", false);
            at(column(dsl, "orders", "status"), "list").put("defaultSort", "ASC");
            at(column(dsl, "orders", "id"), "list").put("defaultSort", null);
        });
        grant("MAIN", "READ", "sales");

        // 指定が無ければ DSL の並び、その後ろに主キー
        assertThat(ids(Map.of())).isEqualTo(List.of("2", "1", "3"));
        assertThat(ids(sort("amount", true))).isEqualTo(List.of("2", "1", "3"));
        assertThat(ids(sort("order", false))).as("NULL の位置は、DB によらず同じ").isEqualTo(List.of("3", "1", "2"));
        assertThat(ids(sort("order", true))).isEqualTo(List.of("2", "1", "3"));
        assertThat(search("orders", sort("note", false))).hasStatus(400);

        MvcTestResult page = search("orders", Map.of("page", 1, "size", 20));
        assertThat(value(page, "$.total")).isEqualTo(3);
        assertThat(value(page, "$.definitionVersion")).isEqualTo(value(definition("orders"), "$.version"));
        assertThat(ids(Map.of("page", 2, "size", 20))).isEmpty();
        assertThat(search("orders", Map.of("size", 30))).hasStatus(400);
        assertThat(search("orders", Map.of("page", 0))).hasStatus(400);
    }

    @Test
    void どの型も_決まった形で読める() {
        useDsl(dsl -> at(column(dsl, "typed", "uid"), "detail").put("visible", true));
        grant("MAIN", "READ", "sales");

        MvcTestResult result = search("typed", Map.of());

        Map<String, String> values = read(result, "$.items[0].values");
        assertThat(values)
                .containsEntry("small", "40000")
                .containsEntry("big", "9223372036854775807")
                .containsEntry("dec", "123456789012345.12345")
                .containsEntry("flag", "true")
                .containsEntry("d", "2026-12-27")
                .containsEntry("t", "09:30:00")
                .containsEntry("dt", "2026-12-27T09:30:00.123456")
                .containsEntry("dt3", "2026-12-27T09:30:00.123")
                .containsEntry("dtz", "2026-12-27T00:30:00.123456Z")
                .containsEntry("uid", "0b0c0d0e-0000-4000-8000-0000000000ff")
                .containsEntry("calc", "2");
        assertThat(this.<Map<String, String>>read(result, "$.items[1].values").get("dt"))
                .isNull();
    }

    @Test
    void どんな名前のテーブルと列でも使える() {
        useDsl();
        grant("MAIN", "READ", "sales");
        assertThat(value(search("商品マスタ", condition("商品名", "CONTAINS", "ん")), "$.items[0].values.商品コード"))
                .isEqualTo("P1");
        assertThat(value(search("Mixed `Case", condition("with space; '", "EQ", "x")), "$.total"))
                .isEqualTo(1);
        assertThat(value(getRow("Mixed `Case", Map.of("CamelCol", "1")), "$.key"))
                .isEqualTo(Map.of("CamelCol", "1"));
        assertThat(value(search("order_view", Map.of()), "$.total")).isEqualTo(3);
    }

    @Test
    void 長い文字は_一覧では切り_詳細では全文を返す() {
        createTables(
                List.of("e_long"),
                "CREATE TABLE \"sales\".\"e_long\" (\"id\" INT NOT NULL PRIMARY KEY, \"body\" TEXT)",
                "INSERT INTO \"sales\".\"e_long\" VALUES (1, '" + "𠮷".repeat(1_001) + "')",
                "INSERT INTO \"sales\".\"e_long\" VALUES (2, '" + "𠮷".repeat(1_000) + "')");
        useDsl(dsl -> at(column(dsl, "e_long", "body"), "list").putAll(Map.of("visible", true, "order", 2)));
        grant("MAIN", "READ", "sales");

        MvcTestResult rows = search("e_long", Map.of());

        assertThat(value(rows, "$.items[0].values.body")).isEqualTo("𠮷".repeat(1_000));
        assertThat(value(rows, "$.items[*].truncated")).isEqualTo(List.of(List.of("body"), List.of()));
        MvcTestResult row = getRow("e_long", Map.of("id", "1"));
        assertThat(value(row, "$.values.body")).isEqualTo("𠮷".repeat(1_001));
        // 切っても、版は全文から作る
        assertThat(value(row, "$.rowVersion")).isEqualTo(value(rows, "$.items[0].rowVersion"));
    }

    // ---- 絞り込み（REC-011）

    @Test
    void 条件で絞り込める() {
        useDsl();
        grant("MAIN", "READ", "sales");

        assertThat(ids(condition("status", "EQ", "NEW"))).isEqualTo(List.of("1", "3"));
        assertThat(ids(condition("order", "NE", "3"))).as("NULL の行も出る").isEqualTo(List.of("2", "3"));
        assertThat(ids(condition("amount", "BETWEEN", "99", "500"))).isEqualTo(List.of("1", "3"));
        assertThat(ids(condition("amount", "LT", "500"))).isEqualTo(List.of("3"));
        assertThat(ids(condition("id", "IN", "1", "2", "99"))).isEqualTo(List.of("1", "2"));
        assertThat(ids(condition("note", "IS_NULL"))).isEqualTo(List.of("1"));
        assertThat(ids(condition("note", "IS_NOT_NULL"))).isEqualTo(List.of("2", "3"));
        assertThat(ids(condition("note", "EQ", ""))).isEqualTo(List.of("2"));
        assertThat(ids(condition("note", "NOT_CONTAINS", "前"))).isEqualTo(List.of("1", "2"));
        assertThat(ids(condition("customer_code", "STARTS_WITH", "C00"))).hasSize(3);
        // % と _ は、そのままの文字として探す
        assertThat(ids(condition("customer_code", "CONTAINS", "C%"))).isEmpty();
        assertThat(ids(condition("customer_code", "ENDS_WITH", "_01"))).isEmpty();
        for (var item : Map.of(
                        "flag", "true",
                        "d", "2026-12-27",
                        "t", "09:30:00",
                        "dt", "2026-12-27T09:30:00.123456",
                        "dtz", "2026-12-27T00:30:00.123456Z",
                        "big", "9223372036854775807",
                        "dec", "123456789012345.12345",
                        "uid", "0b0c0d0e-0000-4000-8000-0000000000ff")
                .entrySet()) {
            assertThat(value(search("typed", condition(item.getKey(), "EQ", item.getValue())), "$.total"))
                    .as(item.getKey())
                    .isEqualTo(1);
        }
        assertThat(value(search("typed", condition("bin", "IS_NOT_NULL")), "$.total"))
                .isEqualTo(1);
    }

    @Test
    void 正しくない条件は_どの条件かを示して断る() {
        useDsl();
        grant("MAIN", "READ", "sales");
        grant("MAIN", "NONE", "sales", "orders", "note");

        MvcTestResult result = search(
                "orders",
                Map.of(
                        "conditions",
                        List.of(
                                Map.of("column", "status", "operator", "EQ", "values", List.of("NEW")),
                                Map.of("column", "amount", "operator", "EQ", "values", List.of("abc")),
                                Map.of("column", "note", "operator", "IS_NULL", "values", List.of()),
                                Map.of("column", "amount", "operator", "CONTAINS", "values", List.of("1")),
                                Map.of("column", "id", "operator", "BETWEEN", "values", List.of("1")))));

        assertThat(result).hasStatus(400);
        assertThat(value(result, "$.fieldErrors[*].field"))
                .isEqualTo(List.of(
                        "conditions[1].values",
                        "conditions[2].column",
                        "conditions[3].operator",
                        "conditions[4].values"));
    }

    private long sqlCount() {
        return meters.find("ms.target.sql").timers().stream()
                .mapToLong(Timer::count)
                .sum();
    }

    /** DSL に無い名前は、対象DB に届く前に断る（COM-023）。 */
    @Test
    void 細工した名前は_どの_API_でも断り_対象DB_に_SQL_を流さない() {
        useDsl();
        grantAll();
        String evil = "x\" = 1 OR 1=1 --";
        Object version = value(definition("orders"), "$.version");
        Object rowVersion = value(getRow("orders", Map.of("id", "1")), "$.rowVersion");
        List<Map.Entry<String, Map<String, Object>>> requests = new ArrayList<>();
        for (Map<String, Object> place : List.of(
                Map.<String, Object>of("schema", evil, "table", "orders"),
                Map.<String, Object>of("schema", "sales", "table", evil))) {
            for (String path : List.of(
                    "definition",
                    "search",
                    "export",
                    "get",
                    "apply",
                    "references/options",
                    "references/search",
                    "references/label")) {
                Map<String, Object> body = new HashMap<>(place);
                body.put("key", Map.of("id", "1"));
                body.put("definitionVersion", version);
                body.put("changes", List.of(Map.of("operation", "CREATE", "values", Map.of("status", "x"))));
                body.put("column", "customer_code");
                requests.add(Map.entry(path, body));
            }
        }
        for (var more : List.<Map.Entry<String, Map<String, Object>>>of(
                Map.entry("search", condition(evil, "EQ", "1")),
                Map.entry("search", sort(evil, false)),
                Map.entry("export", condition(evil, "EQ", "1")),
                Map.entry("get", Map.of("key", Map.of(evil, "1"))),
                Map.entry("references/search", Map.of("column", evil)),
                Map.entry(
                        "references/search",
                        Map.of(
                                "column",
                                "customer_code",
                                "filters",
                                List.of(Map.of("column", evil, "values", List.of("1"))))),
                Map.entry(
                        "apply",
                        Map.of(
                                "definitionVersion",
                                version,
                                "changes",
                                List.of(Map.of(
                                        "operation",
                                        "UPDATE",
                                        "key",
                                        Map.of(evil, "1"),
                                        "rowVersion",
                                        rowVersion,
                                        "values",
                                        Map.of("status", "x"))))))) {
            Map<String, Object> body = new HashMap<>(Map.of("schema", "sales", "table", "orders"));
            body.putAll(more.getValue());
            requests.add(Map.entry(more.getKey(), body));
        }

        long before = sqlCount();
        assertThat(before).isPositive();
        for (var request : requests) {
            MvcTestResult result = post("/api/records/" + request.getKey(), user, request.getValue());
            assertThat(result.getResponse().getStatus())
                    .as(request + " " + body(result))
                    .isIn(400, 404);
            assertThat(sqlCount()).as(request.toString()).isEqualTo(before);
        }
        MvcTestResult csv = upload(
                "/api/records/import",
                user,
                ("id,\"" + evil.replace("\"", "\"\"") + "\"\n1,2\n").getBytes(StandardCharsets.UTF_8),
                Map.of("schema", "sales", "table", "orders", "definitionVersion", version.toString()));
        assertThat(csv).hasStatus(400);
        assertThat(sqlCount()).isEqualTo(before);
    }

    @Test
    void MySQL_と_MariaDB_の_読めない日付があっても_一覧は失敗しない() {
        if (isPostgreSql()) {
            // 0000-00-00 を入れられるのは、MySQL と MariaDB だけ
            return;
        }
        createTables(
                List.of("e_zero"),
                "SET SESSION sql_mode = ''",
                "CREATE TABLE \"sales\".\"e_zero\" (\"id\" INT NOT NULL PRIMARY KEY, \"d\" DATE, \"dt\" DATETIME)",
                "INSERT INTO \"sales\".\"e_zero\" VALUES (1, '0000-00-00', '0000-00-00 00:00:00')",
                "INSERT INTO \"sales\".\"e_zero\" VALUES (2, '2026-12-27', '2026-12-27 09:30:00')");
        useDsl();
        grantAll();

        MvcTestResult rows = search("e_zero", Map.of());

        assertThat(rows).as(body(rows)).hasStatusOk();
        assertThat(value(rows, "$.items[0].values.d")).isEqualTo("0000-00-00");
        assertThat(value(rows, "$.items[1].values.dt")).isEqualTo("2026-12-27T09:30:00");
        assertThat(apply("e_zero", List.of(change("UPDATE", "e_zero", Map.of("id", "1"), Map.of("d", "2000-01-01")))))
                .hasStatusOk();
    }

    @Test
    void テーブルが無くなっていたら_食い違いを伝える() {
        createTables(List.of("e_gone"), "CREATE TABLE \"sales\".\"e_gone\" (\"id\" INT NOT NULL PRIMARY KEY)");
        useDsl();
        grant("MAIN", "READ", "sales");
        assertThat(search("e_gone", Map.of())).hasStatusOk();
        target.execute("DROP TABLE \"sales\".\"e_gone\"");
        assertThat(value(search("e_gone", Map.of()), "$.code")).isEqualTo("TARGET_DB_MISMATCH");
    }

    // ---- 参照（REC-030〜033）

    private MvcTestResult reference(String kind, String column, Map<String, ?> options) {
        Map<String, Object> body = new HashMap<>(options);
        body.put("column", column);
        return records("references/" + kind, "orders", body);
    }

    @Test
    void 参照先の選択肢を_見出しの順に返す() {
        useDsl(dsl -> at(column(dsl, "orders", "customer_code"), "options").put("labelColumn", "name"));
        grant("MAIN", "FULL", "sales");
        assertThat(value(definition("orders"), "$.columns[?(@.reference != null)].name"))
                .isEqualTo(List.of("customer_code"));

        MvcTestResult options = reference("options", "customer_code", Map.of());
        assertThat(options).as(body(options)).hasStatusOk();
        assertThat(value(options, "$.tooMany")).isEqualTo(false);
        assertThat(this.<List<String>>read(options, "$.items[*].value")).containsExactlyInAnyOrder("C001", "C002");
        assertThat(value(options, "$.items[?(@.value == 'C001')].label")).isEqualTo(List.of("山田商店"));
        assertThat(value(reference("label", "customer_code", Map.of("value", "C002")), "$.label"))
                .isEqualTo("鈴木工業");
        assertThat(value(reference("label", "customer_code", Map.of("value", "C999")), "$.label"))
                .isNull();
        assertThat(reference("options", "status", Map.of())).hasStatus(404);

        // 参照先を読めなければ、選べない
        grant("MAIN", "NONE", "sales", "customers", "name");
        assertThat(value(definition("orders"), "$.columns[2].reference")).isNull();
        assertThat(value(definition("orders"), "$.columns[2].update")).isEqualTo("REFERENCE_NOT_READABLE");
        for (String kind : List.of("options", "search", "label")) {
            assertThat(reference(kind, "customer_code", Map.of("value", "C001")))
                    .hasStatus(404);
        }
    }

    @Test
    void 検索して選べる() {
        useDsl(dsl -> {
            Map<String, Object> column = column(dsl, "orders", "customer_code");
            column.put("formPart", "lookup");
            column.put(
                    "options",
                    Map.of(
                            "source",
                            "LOOKUP",
                            "table",
                            "customers",
                            "valueColumn",
                            "code",
                            "labelColumn",
                            "name",
                            "lookupSearch",
                            List.of(
                                    Map.of("column", "name", "operator", "CONTAINS"),
                                    Map.of("column", "phone", "operator", "EQUALS")),
                            "lookupList",
                            List.of(Map.of("column", "name", "order", 2), Map.of("column", "code", "order", 1))));
            at(column, "search").put("operator", "EQUALS");
        });
        grant("MAIN", "FULL", "sales");
        grant("MAIN", "NONE", "sales", "customers", "phone");

        // 読めない列は、条件にも一覧にも出さない
        assertThat(value(definition("orders"), "$.columns[2].reference.search[*].name"))
                .isEqualTo(List.of("name"));
        MvcTestResult all = reference("search", "customer_code", Map.of());
        assertThat(all).as(body(all)).hasStatusOk();
        assertThat(value(all, "$.columns[*].name")).isEqualTo(List.of("code", "name"));
        assertThat(value(all, "$.rows.length()")).isEqualTo(2);
        assertThat(value(all, "$.hasNext")).isEqualTo(false);
        MvcTestResult found = reference(
                "search",
                "customer_code",
                Map.of("filters", List.of(Map.of("column", "name", "values", List.of("山田")))));
        assertThat(value(found, "$.rows"))
                .isEqualTo(List.of(Map.of("value", "C001", "label", "山田商店", "values", List.of("C001", "山田商店"))));
        assertThat(value(
                        reference(
                                "search",
                                "customer_code",
                                Map.of("filters", List.of(Map.of("column", "name", "values", List.of(""))))),
                        "$.rows.length()"))
                .isEqualTo(2);
        assertThat(reference(
                        "search",
                        "customer_code",
                        Map.of("filters", List.of(Map.of("column", "phone", "values", List.of("1"))))))
                .hasStatus(400);
        assertThat(reference("search", "customer_code", Map.of("page", 0))).hasStatus(400);
        assertThat(reference("options", "customer_code", Map.of())).hasStatus(404);
    }

    @Test
    void 選択肢が多すぎれば_検索して選ぶ形にする() {
        String values = IntStream.rangeClosed(1, 201)
                .mapToObj(i -> "(" + i + ", '名前" + i + "')")
                .collect(Collectors.joining(", "));
        createTables(
                List.of("e_many"),
                "CREATE TABLE \"sales\".\"e_many\" (\"id\" INT NOT NULL PRIMARY KEY, \"name\" VARCHAR(20))",
                "INSERT INTO \"sales\".\"e_many\" VALUES " + values);
        useDsl(dsl -> {
            Map<String, Object> column = column(dsl, "orders", "order");
            column.put("formPart", "select");
            column.put(
                    "options",
                    Map.of("source", "REFERENCE", "table", "e_many", "valueColumn", "id", "labelColumn", "name"));
        });
        grant("MAIN", "FULL", "sales");

        MvcTestResult options = reference("options", "order", Map.of());
        assertThat(value(options, "$.tooMany")).isEqualTo(true);
        assertThat(value(options, "$.items")).isEqualTo(List.of());
        assertThat(value(reference("search", "order", Map.of()), "$.hasNext")).isEqualTo(true);
        MvcTestResult last = reference("search", "order", Map.of("page", 11));
        assertThat(value(last, "$.rows.length()")).isEqualTo(1);
        assertThat(value(last, "$.hasNext")).isEqualTo(false);
        MvcTestResult found = reference(
                "search",
                "order",
                Map.of(
                        "filters",
                        List.of(
                                Map.of("column", "id", "values", List.of("20")),
                                Map.of("column", "name", "values", List.of("名前2")))));
        assertThat(value(found, "$.rows[*].value")).isEqualTo(List.of("20"));

        target.execute("DELETE FROM \"sales\".\"e_many\" WHERE \"id\" = 201");
        assertThat(value(reference("options", "order", Map.of()), "$.items.length()"))
                .isEqualTo(200);
    }

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UsePostgreSql.class)
    static class PostgreSqlTest extends RecordViewTest {

        @Test
        void 列挙型と_無限の日時も読める() {
            target.execute("DROP TABLE IF EXISTS \"sales\".\"e_pg\"", "DROP TYPE IF EXISTS \"sales\".\"mood\"");
            createTables(
                    List.of("e_pg"),
                    "CREATE TYPE \"sales\".\"mood\" AS ENUM ('good', 'bad')",
                    "CREATE TABLE \"sales\".\"e_pg\" (\"id\" INT NOT NULL PRIMARY KEY, \"mood\" \"sales\".\"mood\","
                            + " \"until\" DATE, \"at\" TIMESTAMP, \"atz\" TIMESTAMPTZ)",
                    "INSERT INTO \"sales\".\"e_pg\" VALUES (1, 'good', 'infinity', '-infinity', 'infinity')",
                    "INSERT INTO \"sales\".\"e_pg\" VALUES (2, 'bad', '2026-12-27', NULL, NULL)");
            useDsl();
            grant("MAIN", "READ", "sales");

            MvcTestResult rows = search("e_pg", Map.of());

            assertThat(value(rows, "$.items[0].values.until")).isEqualTo("infinity");
            assertThat(value(rows, "$.items[0].values.at")).isEqualTo("-infinity");
            assertThat(value(rows, "$.items[0].values.atz")).isEqualTo("infinity");
            // 列挙型の候補に無い値は、当たらないだけ
            assertThat(value(search("e_pg", condition("mood", "EQ", "ugly")), "$.total"))
                    .isEqualTo(0);
            assertThat(value(search("e_pg", condition("mood", "IN", "good", "ugly")), "$.total"))
                    .isEqualTo(1);
            assertThat(target.product()).isEqualTo(Product.POSTGRESQL);
        }
    }

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMySql.class)
    static class MySqlTest extends RecordViewTest {}

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMariaDb.class)
    static class MariaDbTest extends RecordViewTest {}
}
