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

import cherry.mastersmith.audit.AuditType;
import cherry.mastersmith.support.TargetServer;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** 反映（REC-020〜024）。 */
abstract class RecordApplyTest extends RecordTest {

    private void assertRejected(MvcTestResult result, String... errors) {
        assertThat(result).as(body(result)).hasStatus(409);
        assertThat(value(result, "$.code")).isEqualTo("CHANGES_REJECTED");
        assertThat(rowErrors(result)).containsExactly(errors);
    }

    private void assertInvalid(MvcTestResult result, String... errors) {
        assertThat(result).as(body(result)).hasStatus(400);
        assertThat(rowErrors(result)).containsExactlyInAnyOrder(errors);
    }

    private void useFamily() {
        createFamily();
        useDsl();
        grantAll();
    }

    @Test
    void 追加と変更と削除を_まとめて反映できる() {
        useFamily();
        MvcTestResult result = apply(
                "e_child",
                List.of(
                        // 削除 → 変更 → 追加の順に行うため、消した行の値をすぐに使える
                        create(Map.of("parent", "P2", "email", "b@x")),
                        change("UPDATE", "e_child", Map.of("id", "1"), Map.of("amount", "12.5", "qty", "9")),
                        change("DELETE", "e_child", Map.of("id", "2"), Map.of())));

        assertThat(result).as(body(result)).hasStatusOk();
        assertThat(body(result)).isEqualTo("{\"created\":1,\"updated\":1,\"deleted\":1}");
        assertThat(child("amount", "1")).isEqualTo("12.50");
        assertThat(child("qty", "1")).isEqualTo("9");
        assertThat(childCount()).isEqualTo("2");
        // 書いていない列には、DB の既定値が入る
        assertThat(child("qty", "3")).isEqualTo("7");
        String detail = auditEvents().stream()
                .filter(event -> event.getType() == AuditType.RECORDS_APPLIED)
                .findFirst()
                .orElseThrow()
                .getDetail();
        assertThat(detail)
                .contains("\"role\":\"販売\"", "\"created\":1")
                .contains("{\"operation\":\"UPDATE\",\"key\":{\"id\":\"1\"},\"columns\":")
                .contains("{\"operation\":\"CREATE\",\"key\":{\"id\":\"3\"}")
                .doesNotContain("b@x", "12.5");
    }

    @Test
    void 対象DB_が断ったら_どの行のどの列かを示し_何も変えない() {
        useFamily();
        Map<String, Object> good = change("UPDATE", "e_child", Map.of("id", "1"), Map.of("qty", "5"));
        assertRejected(
                apply(
                        "e_child",
                        List.of(
                                good,
                                change("UPDATE", "e_child", Map.of("id", "2"), Map.of("email", "a@x", "qty", "3")))),
                "1 email DUPLICATE");
        assertThat(child("qty", "1")).isEqualTo("1");
        assertRejected(
                apply("e_parent", List.of(change("DELETE", "e_parent", Map.of("code", "P1"), Map.of()))),
                "0 null REFERENCED");
        MvcTestResult check =
                apply("e_child", List.of(good, change("UPDATE", "e_child", Map.of("id", "2"), Map.of("qty", "-1"))));
        assertThat(check).hasStatus(409);
        assertThat(value(check, "$.rowErrors[0].index")).isEqualTo(1);
        assertThat(value(check, "$.rowErrors[0].reason")).isEqualTo("VALUE_REJECTED");
        MvcTestResult duplicate = apply("e_parent", List.of(create(Map.of("code", "P1"))));
        assertThat(value(duplicate, "$.rowErrors[0].reason")).isEqualTo("DUPLICATE");

        assertThat(childCount()).isEqualTo("2");
        assertThat(child("qty", "1")).isEqualTo("1");
        assertThat(audits()).contains("RECORDS_APPLIED:FAILURE:CHANGES_REJECTED");
        assertThat(audits()).doesNotContain("RECORDS_APPLIED:SUCCESS");

        // 書き込みの利用者に、このテーブルへの権限が無い
        Map<String, String> locked = Map.of("a", "1");
        for (var change : List.of(
                change("UPDATE", "locked", locked, Map.of("b", "x")),
                change("DELETE", "locked", locked, Map.of()),
                create(Map.of("a", "9")))) {
            assertRejected(apply("locked", List.of(change)), "0 null DENIED_BY_DATABASE");
        }
    }

    @Test
    void 入力の誤りは_すべての行の分を返し_対象DB_には書かない() {
        createFamily();
        useDsl(dsl -> {
            Map<String, Object> email = column(dsl, "e_child", "email");
            addRule(email, "minLength", 3);
            addRule(email, "pattern", "[a-z@]*");
            Map<String, Object> qty = column(dsl, "e_child", "qty");
            addRule(qty, "min", 1);
            addRule(qty, "max", 10);
        });
        grantAll();
        Map<String, String> one = Map.of("id", "1");
        Map<String, String> two = Map.of("id", "2");
        assertInvalid(
                apply(
                        "e_child",
                        List.of(
                                change("UPDATE", "e_child", one, nullable("parent", null)),
                                change("UPDATE", "e_child", two, Map.of("amount", "1234567.891", "parent", "")),
                                create(Map.of("qty", "x", "no_such", "1")))),
                "0 parent REQUIRED",
                "1 amount TOO_MANY_DIGITS",
                "1 parent REQUIRED",
                "2 qty INVALID_VALUE",
                "2 null NOT_ALLOWED",
                "2 parent REQUIRED");
        assertInvalid(
                apply(
                        "e_child",
                        List.of(
                                change("UPDATE", "e_child", one, Map.of("email", "a@", "qty", "0")),
                                change("UPDATE", "e_child", two, Map.of("email", "A@X", "qty", "11")),
                                create(Map.of("parent", "x".repeat(11), "email", "@".repeat(51))),
                                create(Map.of("parent", "無い")),
                                // 1から10まで（両端を含む）。空の文字は、必須でなければ通す
                                create(Map.of("parent", "P1", "qty", "10", "email", "")))),
                "0 email TOO_SHORT",
                "0 qty OUT_OF_RANGE",
                "1 email PATTERN_MISMATCH",
                "1 qty OUT_OF_RANGE",
                "2 parent TOO_LONG",
                "2 email TOO_LONG",
                "3 parent REFERENCE_NOT_FOUND");

        // 同じ行への2つの変更、足りない主キー、版の無い変更、空の変更
        Map<String, Object> twice = change("UPDATE", "e_child", one, Map.of("qty", "2"));
        assertInvalid(apply("e_child", List.of(twice, twice)), "1 null DUPLICATE");
        Map<String, Object> noVersion = new HashMap<>(twice);
        noVersion.remove("rowVersion");
        assertInvalid(apply("e_child", List.of(noVersion)), "0 null REQUIRED");
        assertInvalid(apply("e_child", List.of(change("UPDATE", "e_child", one, Map.of()))), "0 null REQUIRED");
        assertThat(apply("e_child", List.of())).hasStatus(400);
        assertThat(child("qty", "1")).isEqualTo("1");
        assertThat(childCount()).isEqualTo("2");
    }

    @Test
    void 固定の選択肢と_参照と_一意は_対象DB_に制約が無くても確かめる() {
        createTables(
                List.of("e_loose"),
                "CREATE TABLE \"sales\".\"e_loose\" (\"id\" INT NOT NULL PRIMARY KEY, \"kind\" INT,"
                        + " \"code\" VARCHAR(10), \"customer\" VARCHAR(10), \"up\" INT)",
                "INSERT INTO \"sales\".\"e_loose\" VALUES (1, 1, 'A', 'C001', NULL)",
                "INSERT INTO \"sales\".\"e_loose\" VALUES (2, 9, 'B', '無い', NULL)");
        useDsl(dsl -> {
            Map<String, Object> kind = column(dsl, "e_loose", "kind");
            kind.put("formPart", "radio");
            kind.put(
                    "options",
                    Map.of(
                            "source",
                            "FIXED",
                            "items",
                            List.of(
                                    Map.of("value", "1", "label", Map.of("ja", "一", "en", "one")),
                                    Map.of("value", "2", "label", Map.of("ja", "二", "en", "two")))));
            addRule(column(dsl, "e_loose", "code"), "unique", null);
            Map<String, Object> customer = column(dsl, "e_loose", "customer");
            customer.put("formPart", "select");
            customer.put(
                    "options",
                    Map.of("source", "REFERENCE", "table", "customers", "valueColumn", "code", "labelColumn", "name"));
            Map<String, Object> up = column(dsl, "e_loose", "up");
            up.put("formPart", "select");
            up.put(
                    "options",
                    Map.of("source", "REFERENCE", "table", "e_loose", "valueColumn", "id", "labelColumn", "code"));
        });
        grantAll();
        Map<String, String> one = Map.of("id", "1");
        Map<String, String> two = Map.of("id", "2");

        assertInvalid(
                apply(
                        "e_loose",
                        List.of(
                                change("UPDATE", "e_loose", one, Map.of("kind", "3", "customer", "C009")),
                                create(Map.of("id", "3", "customer", "C009", "up", "77")),
                                // 自分のテーブルを指す列には、一緒に作る行の値も使える
                                create(Map.of("id", "4", "up", "3")))),
                "0 kind NOT_A_CHOICE",
                "0 customer REFERENCE_NOT_FOUND",
                "1 customer REFERENCE_NOT_FOUND",
                "1 up REFERENCE_NOT_FOUND");
        assertInvalid(
                apply("e_loose", List.of(change("UPDATE", "e_loose", two, Map.of("code", "A")))), "0 code DUPLICATE");
        assertInvalid(
                apply(
                        "e_loose",
                        List.of(create(Map.of("id", "5", "code", "Z")), create(Map.of("id", "6", "code", "Z")))),
                "0 code DUPLICATE",
                "1 code DUPLICATE");
        assertThat(target.queryString("SELECT COUNT(*) FROM \"sales\".\"e_loose\""))
                .isEqualTo("2");
        // 変えていない列は確かめない。入れ替えた後に重ならなければ通る
        MvcTestResult swapped = apply(
                "e_loose",
                List.of(
                        change("UPDATE", "e_loose", one, Map.of("code", "B", "kind", "2")),
                        change("UPDATE", "e_loose", two, Map.of("code", "A"))));
        assertThat(swapped).as(body(swapped)).hasStatusOk();
    }

    @Test
    void 参照されている側か_参照する側かを_操作から見分ける() {
        createTables(
                List.of("r_child", "r_parent"),
                "CREATE TABLE \"sales\".\"r_parent\" (\"id\" INT NOT NULL PRIMARY KEY, \"alt\" INT NOT NULL UNIQUE)",
                "CREATE TABLE \"sales\".\"r_child\" (\"id\" INT NOT NULL PRIMARY KEY, \"parent\" INT,"
                        + " CONSTRAINT \"fk_r_child\" FOREIGN KEY (\"parent\") REFERENCES \"sales\".\"r_parent\" (\"alt\")"
                        + " ON DELETE RESTRICT)",
                "INSERT INTO \"sales\".\"r_parent\" VALUES (1, 10)",
                "INSERT INTO \"sales\".\"r_child\" VALUES (1, 10)");
        useDsl(dsl -> column(dsl, "r_child", "parent").putAll(options()));
        grantAll();
        Map<String, String> one = Map.of("id", "1");
        assertRejected(apply("r_parent", List.of(change("DELETE", "r_parent", one, Map.of()))), "0 null REFERENCED");
        assertRejected(
                apply("r_parent", List.of(change("UPDATE", "r_parent", one, Map.of("alt", "11")))),
                "0 null REFERENCED");
        assertRejected(
                apply("r_child", List.of(change("UPDATE", "r_child", one, Map.of("parent", "99")))),
                "0 parent REFERENCE_NOT_FOUND");
    }

    /** 選択肢を外して、対象DB の外部キーに断らせる。 */
    private static Map<String, Object> options() {
        Map<String, Object> result = new HashMap<>(Map.of("formPart", "number"));
        result.put("options", null);
        return result;
    }

    // ---- 同時編集（REC-024）

    @Test
    void ほかの人が先に変えた行は_今の値を返して止める() {
        useFamily();
        Map<String, Object> mine = change("UPDATE", "e_child", Map.of("id", "1"), Map.of("qty", "5"));
        Map<String, Object> deleted = change("DELETE", "e_child", Map.of("id", "2"), Map.of());
        target.execute("UPDATE \"sales\".\"e_child\" SET \"amount\" = 3 WHERE \"id\" = 1");
        target.execute("DELETE FROM \"sales\".\"e_child\" WHERE \"id\" = 2");

        MvcTestResult result = apply("e_child", List.of(mine, deleted));

        assertRejected(result, "0 null ROW_CHANGED", "1 null ROW_NOT_FOUND");
        assertThat(value(result, "$.rowErrors[0].current.values.amount")).isEqualTo("3.00");
        assertThat(child("qty", "1")).isEqualTo("1");

        // 今の版に付け替えれば、反映できる
        Map<String, Object> again = new HashMap<>(mine);
        again.put("rowVersion", value(result, "$.rowErrors[0].current.rowVersion"));
        assertThat(apply("e_child", List.of(again))).hasStatusOk();
        assertThat(child("qty", "1")).isEqualTo("5");
        assertThat(child("amount", "1")).isEqualTo("3.00");
    }

    @Test
    void 定義が変わっていたら_止める() {
        useFamily();
        Object version = value(definition("e_child"), "$.version");
        Map<String, Object> mine = change("UPDATE", "e_child", Map.of("id", "1"), Map.of("qty", "5"));
        grant("MAIN", "READ", "sales", "e_child", "amount");

        MvcTestResult result = apply("e_child", List.of(mine), version);

        assertThat(result).hasStatus(409);
        assertThat(value(result, "$.code")).isEqualTo("REVISION_CHANGED");
        assertThat(child("qty", "1")).isEqualTo("1");
        assertInvalid(
                apply(
                        "e_child",
                        List.of(change("UPDATE", "e_child", Map.of("id", "1"), Map.of("amount", "5", "id", "9")))),
                "0 amount NO_PERMISSION",
                "0 id PRIMARY_KEY");
    }

    // ---- 型

    @Test
    void どの型も_読んだ値をそのまま書き戻せ_変えることもできる() {
        useDsl(dsl -> {
            at(column(dsl, "typed", "uid"), "detail").put("visible", true);
            at(column(dsl, "typed", "calc"), "detail").put("visible", true);
        });
        grantAll();
        Map<String, String> key = Map.of("id", "1");
        MvcTestResult before = getRow("typed", key);
        Map<String, String> values = new HashMap<>(this.<Map<String, String>>read(before, "$.values"));
        // calc は、対象DB が計算する列。DSL には印が無いので、書けば対象DB が断る
        values.keySet().removeAll(List.of("id", "bin", "js", "calc"));
        assertThat(values).hasSizeGreaterThanOrEqualTo(10);

        MvcTestResult same = apply("typed", List.of(change("UPDATE", "typed", key, values)));

        assertThat(same).as(body(same)).hasStatusOk();
        assertThat(value(getRow("typed", key), "$.rowVersion")).isEqualTo(value(before, "$.rowVersion"));

        Map<String, String> next = Map.of(
                "big", "-9223372036854775808",
                "dec", "-0.00001",
                "dbl", "0.1",
                "flag", "false",
                "d", "1999-01-02",
                "t", "23:59:58",
                "dt", "2000-02-29T00:00:00.000001",
                "dtz", "2001-12-31T15:00:00.5Z",
                "uid", "ffffffff-0000-4000-8000-0000000000ff");
        assertThat(apply("typed", List.of(change("UPDATE", "typed", key, next))))
                .hasStatusOk();
        assertThat(this.<Map<String, String>>read(getRow("typed", key), "$.values"))
                .containsAllEntriesOf(next);
        Map<String, String> nulls = new HashMap<>();
        next.keySet().forEach(name -> nulls.put(name, null));
        assertThat(apply("typed", List.of(change("UPDATE", "typed", key, nulls))))
                .hasStatusOk();
        assertThat(this.<Map<String, String>>read(getRow("typed", key), "$.values"))
                .containsAllEntriesOf(nulls);

        // 共有の見本を元に戻す
        assertThat(apply("typed", List.of(change("UPDATE", "typed", key, values))))
                .hasStatusOk();
        assertThat(value(getRow("typed", key), "$.rowVersion")).isEqualTo(value(before, "$.rowVersion"));

        MvcTestResult calculated = apply("typed", List.of(change("UPDATE", "typed", key, Map.of("calc", "9"))));
        assertThat(calculated).as(body(calculated)).hasStatus(409);
        assertThat(value(calculated, "$.rowErrors[0].reason")).isEqualTo("VALUE_REJECTED");
    }

    @Test
    void 複合の主キーは狙った行だけを変え_主キーの無い表は追加だけできる() {
        createTables(
                List.of("e_items", "e_nokey"),
                "CREATE TABLE \"sales\".\"e_items\" (\"a\" INT NOT NULL, \"b\" INT NOT NULL, \"q\" INT,"
                        + " PRIMARY KEY (\"a\", \"b\"))",
                "CREATE TABLE \"sales\".\"e_nokey\" (\"a\" INT)",
                "INSERT INTO \"sales\".\"e_items\" VALUES (1, 1, 10)",
                "INSERT INTO \"sales\".\"e_items\" VALUES (1, 2, 20)");
        useDsl();
        grantAll();
        Map<String, String> key = Map.of("a", "1", "b", "2");
        assertThat(apply("e_items", List.of(change("UPDATE", "e_items", key, Map.of("q", "21")))))
                .hasStatusOk();
        assertThat(target.queryString("SELECT SUM(\"q\") FROM \"sales\".\"e_items\""))
                .isEqualTo("31");
        Map<String, Object> partial = new HashMap<>(change("DELETE", "e_items", key, Map.of()));
        partial.put("key", Map.of("a", "1"));
        assertInvalid(apply("e_items", List.of(partial)), "0 null INVALID_VALUE");

        Map<String, Object> noKey =
                Map.of("operation", "DELETE", "key", Map.of("a", "1"), "rowVersion", "x", "values", Map.of());
        assertInvalid(apply("e_nokey", List.of(noKey)), "0 null NO_PRIMARY_KEY");
        assertThat(apply("e_nokey", List.of(create(Map.of("a", "5"))))).hasStatusOk();
        // 何も書かない行も作れる
        assertThat(apply("e_nokey", List.of(create(Map.of())))).hasStatusOk();
        assertThat(target.queryString("SELECT COUNT(*) FROM \"sales\".\"e_nokey\""))
                .isEqualTo("2");
        grant("CREATE", "DENY", "sales", "e_nokey");
        assertInvalid(apply("e_nokey", List.of(create(Map.of("a", "6")))), "0 null NO_PERMISSION");
    }

    @Test
    void 変更が多すぎれば断る() {
        useFamily();
        MvcTestResult result = apply("e_child", Collections.nCopies(101, create(Map.of("parent", "P1"))));
        assertThat(result).hasStatus(400);
        assertThat(value(result, "$.fieldErrors[0].reason")).isEqualTo("OUT_OF_RANGE");
        assertThat(childCount()).isEqualTo("2");
    }

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UsePostgreSql.class)
    static class PostgreSqlTest extends RecordApplyTest {

        @Test
        void 確定のときに断られる制約では_どの行かは分からない() {
            createTables(
                    List.of("e_late"),
                    "CREATE TABLE \"sales\".\"e_late\" (\"id\" INT NOT NULL PRIMARY KEY,"
                            + " \"seat\" INT CONSTRAINT \"uq_late\" UNIQUE DEFERRABLE INITIALLY DEFERRED)",
                    "INSERT INTO \"sales\".\"e_late\" VALUES (1, 1)",
                    "INSERT INTO \"sales\".\"e_late\" VALUES (2, 2)");
            useDsl(dsl -> column(dsl, "e_late", "seat").put("validations", List.of()));
            grantAll();

            MvcTestResult late =
                    apply("e_late", List.of(change("UPDATE", "e_late", Map.of("id", "1"), Map.of("seat", "2"))));

            assertThat(late).as(body(late)).hasStatus(409);
            assertThat(rowErrors(late)).containsExactly("null null DUPLICATE");
        }

        /** mastersmith2 と同じく、入力はできない型の主キーでも、行を開いて変えられる（ROL-012）。 */
        @Test
        void 列挙型の主キーでも行を変えられ_時差つきの時刻は時差のまま保つ() {
            target.execute("DROP TABLE IF EXISTS \"sales\".\"e_kind\"", "DROP TYPE IF EXISTS \"sales\".\"kind\"");
            createTables(
                    List.of("e_kind"),
                    "CREATE TYPE \"sales\".\"kind\" AS ENUM ('good', 'bad')",
                    "CREATE TABLE \"sales\".\"e_kind\" (\"kind\" \"sales\".\"kind\", \"ip\" INET, \"opens\" TIMETZ(3),"
                            + " PRIMARY KEY (\"kind\", \"ip\"))",
                    "INSERT INTO \"sales\".\"e_kind\" VALUES ('good', '10.0.0.1', '09:30:00.5+09')",
                    "INSERT INTO \"sales\".\"e_kind\" VALUES ('bad', '10.0.0.2', '24:00:00+00')");
            useDsl();
            grantAll();
            Map<String, String> good = Map.of("kind", "good", "ip", "10.0.0.1");

            assertThat(value(definition("e_kind"), "$.open")).isNull();
            assertThat(value(getRow("e_kind", good), "$.values.opens")).isEqualTo("09:30:00.5+09:00");
            assertThat(value(getRow("e_kind", Map.of("kind", "bad", "ip", "10.0.0.2")), "$.values.opens"))
                    .isEqualTo("24:00:00+00");
            // 同じ時点を指す、別の時差の書き方でも当たる
            for (Map<String, Object> condition : List.of(
                    condition("opens", "EQ", "00:30:00.5Z"),
                    condition("opens", "BETWEEN", "00:30", "01:00:00+00:00"))) {
                assertThat(value(search("e_kind", condition), "$.total")).isEqualTo(1);
            }

            assertThat(apply("e_kind", List.of(change("UPDATE", "e_kind", good, Map.of("opens", "10:15:00-05:00")))))
                    .hasStatusOk();
            assertThat(target.queryString("SELECT \"opens\"::text FROM \"sales\".\"e_kind\" WHERE \"kind\" = 'good'"))
                    .isEqualTo("10:15:00-05");
            assertThat(apply("e_kind", List.of(change("DELETE", "e_kind", good, Map.of()))))
                    .hasStatusOk();
            // 型に合わない主キーは、対象DB が読めない
            assertThat(getRow("e_kind", Map.of("kind", "ugly", "ip", "10.0.0.1")))
                    .hasStatus(400);
        }
    }

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMySql.class)
    static class MySqlTest extends RecordApplyTest {}

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMariaDb.class)
    static class MariaDbTest extends RecordApplyTest {}
}
