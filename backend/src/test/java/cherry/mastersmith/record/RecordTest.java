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

import cherry.mastersmith.support.ApiTest;
import cherry.mastersmith.support.TargetServer;
import cherry.mastersmith.target.Product;
import cherry.mastersmith.target.TargetDatabase;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.yaml.snakeyaml.Yaml;

/** 業務データの API を、対象DB の実物で通すテストの土台。DSL は、実物から生成したものを直して使う。 */
abstract class RecordTest extends ApiTest {

    protected String admin;
    protected String user;
    protected long userId;
    protected TargetServer target;
    private int role;
    private String[] made = {};

    @Autowired
    private TargetDatabase database;

    @BeforeEach
    void setUp() {
        target = TargetServer.of(database.product());
        createUser("admin@example.com", true);
        userId = createUser("taro@example.com", false).getId();
        admin = tokenOf("admin@example.com");
        user = tokenOf("taro@example.com");
        assertThat(post("/api/admin/roles", admin, Map.of("name", "販売"))).hasStatus(201);
        role = read(get("/api/admin/roles", admin), "$[0].id");
        assertThat(post(
                        "/api/admin/roles/" + role + "/assignments",
                        admin,
                        Map.of("userIds", List.of(userId), "groupIds", List.of())))
                .hasStatus(204);
    }

    @AfterEach
    void dropTables() {
        for (String table : made) {
            target.execute("DROP TABLE IF EXISTS \"sales\".\"" + table + "\"");
        }
        made = new String[0];
    }

    protected boolean isPostgreSql() {
        return target.product() == Product.POSTGRESQL;
    }

    /** このテストだけで使う表を作る。{@link #useDsl} より前に呼ぶ。 @param tables 消す順（参照する側が先） */
    protected void createTables(List<String> tables, String... statements) {
        made = tables.toArray(String[]::new);
        dropLeftovers();
        target.execute(statements);
        target.grant(made);
    }

    private void dropLeftovers() {
        for (String table : made) {
            target.execute("DROP TABLE IF EXISTS \"sales\".\"" + table + "\"");
        }
    }

    protected void useDsl() {
        useDsl(_ -> {});
    }

    /** 対象DB から生成した DSL を直して、適用する。 */
    protected void useDsl(Consumer<Map<String, Object>> edit) {
        assertThat(post("/api/admin/dsl/preview/generate", admin, null)).hasStatus(204);
        String generated = new String(
                get("/api/admin/dsl/preview/download", admin).getResponse().getContentAsByteArray(),
                StandardCharsets.UTF_8);
        Map<String, Object> dsl = new Yaml().load(generated);
        edit.accept(dsl);
        applyDsl(admin, objectMapper.writeValueAsString(dsl));
    }

    /** DSL の中の1列。 */
    protected static Map<String, Object> column(Map<String, Object> dsl, String table, String column) {
        return at(dsl, "schemas", "sales", "tables", table, "columns", column);
    }

    @SuppressWarnings("unchecked")
    protected static Map<String, Object> at(Map<String, Object> from, String... path) {
        Map<String, Object> result = from;
        for (String name : path) {
            result = (Map<String, Object>) result.get(name);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    protected static void addRule(Map<String, Object> column, String type, Object value) {
        Map<String, Object> rule = new HashMap<>(Map.of("type", type, "origin", "MANUAL"));
        if (value != null) {
            rule.put("value", value);
        }
        List<Object> rules = Stream.concat(((List<Object>) column.get("validations")).stream(), Stream.of(rule))
                .toList();
        column.put("validations", rules);
    }

    /** @param scope スキーマ・テーブル・列の名前。後ろは省ける */
    protected void grant(String field, String value, String... scope) {
        Map<String, Object> target = new HashMap<>();
        target.put("schema", scope[0]);
        target.put("table", scope.length > 1 ? scope[1] : null);
        target.put("column", scope.length > 2 ? scope[2] : null);
        assertThat(put(
                        "/api/admin/roles/" + role + "/permissions",
                        admin,
                        Map.of("scopes", List.of(target), "field", field, "value", value)))
                .hasStatus(204);
    }

    protected void grantAll() {
        grant("MAIN", "FULL", "sales");
        grant("CREATE", "ALLOW", "sales");
        grant("DELETE", "ALLOW", "sales");
    }

    protected MvcTestResult records(String path, String table, Map<String, ?> options) {
        Map<String, Object> body = new HashMap<>(options);
        body.putIfAbsent("schema", "sales");
        body.put("table", table);
        return post("/api/records/" + path, user, body);
    }

    protected MvcTestResult definition(String table) {
        return records("definition", table, Map.of());
    }

    protected MvcTestResult search(String table, Map<String, ?> options) {
        return records("search", table, options);
    }

    protected MvcTestResult getRow(String table, Map<String, String> key) {
        return records("get", table, Map.of("key", key));
    }

    protected static Map<String, Object> condition(String column, String operator, String... values) {
        return Map.of("conditions", List.of(Map.of("column", column, "operator", operator, "values", List.of(values))));
    }

    protected MvcTestResult apply(String table, List<Map<String, Object>> changes) {
        return apply(table, changes, value(definition(table), "$.version"));
    }

    protected MvcTestResult apply(String table, List<Map<String, Object>> changes, Object version) {
        return records("apply", table, Map.of("definitionVersion", version, "changes", changes));
    }

    /** 今の行を読んで、その版を付けた変更を作る。 */
    protected Map<String, Object> change(
            String operation, String table, Map<String, String> key, Map<String, ?> values) {
        Map<String, Object> result = new HashMap<>();
        result.put("operation", operation);
        if (!operation.equals("CREATE")) {
            result.put("key", key);
            result.put("rowVersion", value(getRow(table, key), "$.rowVersion"));
        }
        result.put("values", values);
        return result;
    }

    protected Map<String, Object> create(Map<String, ?> values) {
        return change("CREATE", null, null, values);
    }

    protected static Map<String, String> nullable(String name, String value) {
        Map<String, String> result = new HashMap<>();
        result.put(name, value);
        return result;
    }

    /** 親と子の表。編集のテストは、共有している見本を壊さないよう、自分用の表で行う。 */
    protected void createFamily() {
        String id = isPostgreSql() ? "BIGINT GENERATED BY DEFAULT AS IDENTITY" : "BIGINT AUTO_INCREMENT";
        createTables(
                List.of("e_child", "e_parent"),
                "CREATE TABLE \"sales\".\"e_parent\" (\"code\" VARCHAR(10) NOT NULL PRIMARY KEY, \"name\" VARCHAR(20))",
                "CREATE TABLE \"sales\".\"e_child\" (\"id\" " + id + " PRIMARY KEY, \"parent\" VARCHAR(10) NOT NULL,"
                        + " \"email\" VARCHAR(50), \"qty\" INT DEFAULT 7 NOT NULL, \"amount\" DECIMAL(8, 2),"
                        + " CONSTRAINT \"uq_child_email\" UNIQUE (\"email\"),"
                        + " CONSTRAINT \"ck_child_qty\" CHECK (\"qty\" >= 0),"
                        + " CONSTRAINT \"fk_child_parent\" FOREIGN KEY (\"parent\")"
                        + " REFERENCES \"sales\".\"e_parent\" (\"code\"))",
                "INSERT INTO \"sales\".\"e_parent\" VALUES ('P1', '親1')",
                "INSERT INTO \"sales\".\"e_parent\" VALUES ('P2', '親2')",
                "INSERT INTO \"sales\".\"e_child\" (\"parent\", \"email\", \"qty\") VALUES ('P1', 'a@x', 1)",
                "INSERT INTO \"sales\".\"e_child\" (\"parent\", \"email\", \"qty\") VALUES ('P1', 'b@x', 2)");
    }

    protected String child(String column, String id) {
        return target.queryString("SELECT \"" + column + "\" FROM \"sales\".\"e_child\" WHERE \"id\" = " + id);
    }

    protected String childCount() {
        return target.queryString("SELECT COUNT(*) FROM \"sales\".\"e_child\"");
    }

    /** 行の誤りを「番号 列 理由」の形で並べる。 */
    protected List<String> rowErrors(MvcTestResult result) {
        return this.<List<Map<String, Object>>>read(result, "$.rowErrors").stream()
                .map(e -> e.get("index") + " " + e.get("column") + " " + e.get("reason"))
                .toList();
    }
}
