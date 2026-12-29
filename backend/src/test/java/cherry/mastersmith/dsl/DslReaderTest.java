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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cherry.mastersmith.dsl.DslError.Kind;
import cherry.mastersmith.dsl.DslModel.FormPart;
import cherry.mastersmith.dsl.DslModel.OptionSource;
import cherry.mastersmith.dsl.DslModel.ValidationType;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

/** DSL の読み込みと検証（DSL-010・DSL-011）。 */
class DslReaderTest {

    private static final long MAX = 10_485_760;

    private final DslReader reader = new DslReader(new DslValidator(), new JsonMapper(), MAX);

    private static final String SAMPLE = resource("valid-sample.yaml");

    static String resource(String name) {
        try (InputStream in = DslReaderTest.class.getResourceAsStream("/dsl/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<DslError> errors(byte[] content) {
        try {
            reader.read(content);
            return List.of();
        } catch (DslReader.InvalidException e) {
            return e.errors();
        }
    }

    private List<DslError> errors(String content) {
        return errors(content.getBytes(StandardCharsets.UTF_8));
    }

    private DslError only(String content) {
        List<DslError> errors = errors(content);
        assertThat(errors).hasSize(1);
        return errors.getFirst();
    }

    /** 見本の一部を書き換えて読む。 */
    private List<DslError> changed(String from, String to) {
        assertThat(SAMPLE).contains(from);
        return errors(
                SAMPLE.replaceFirst(java.util.regex.Pattern.quote(from), java.util.regex.Matcher.quoteReplacement(to)));
    }

    private static String keys(List<DslError> errors) {
        return errors.stream().map(DslError::messageKey).collect(Collectors.joining(" "));
    }

    @Test
    void 正しい_DSL_をモデルにする() throws Exception {
        DslReader.Dsl dsl = reader.read(SAMPLE.getBytes(StandardCharsets.UTF_8));

        DslModel model = dsl.model();
        assertThat(model.schemaName()).isEqualTo("sales");
        assertThat(model.schema().tables()).containsOnlyKeys("dept_mst", "emp_mst", "emp_view");
        assertThat(model.menus()
                        .getFirst()
                        .items()
                        .getFirst()
                        .items()
                        .getFirst()
                        .table())
                .isEqualTo(new DslModel.TableRef("sales", "dept_mst"));
        DslModel.Table emp = model.table("sales", "emp_mst").orElseThrow();
        assertThat(emp.columns().get("dept_code").options().source()).isEqualTo(OptionSource.REFERENCE);
        assertThat(emp.columns().get("boss_dept").formPart()).isEqualTo(FormPart.LOOKUP);
        DslModel.Column code =
                model.table("sales", "dept_mst").orElseThrow().columns().get("dept_code");
        assertThat(code.validation(ValidationType.MAX_LENGTH).orElseThrow().number())
                .isEqualByComparingTo(BigDecimal.TEN);
        assertThat(code.validation(ValidationType.PATTERN).orElseThrow().value())
                .isEqualTo("^[A-Z0-9]+$");
        assertThat(dsl.hash()).hasSize(64);
    }

    @Test
    void mastersmith2_で使っていた_DSL_をそのまま読める() {
        assertThat(errors(resource("internal-db.yaml"))).isEmpty();
    }

    /** 見本の対象DB との違いは、E2E（PostgreSQL）で確かめる。 */
    @Test
    void 開発用の見本の_DSL_を読め_2つは型のほかは同じ() throws Exception {
        DslModel postgresql = sample("postgresql");
        DslModel mysql = sample("mysql");

        assertThat(mysql.menus()).isEqualTo(postgresql.menus());
        assertThat(looks(mysql)).isEqualTo(looks(postgresql));
    }

    private DslModel sample(String name) throws Exception {
        return reader.read(Files.readAllBytes(Path.of("../dev/sample", name + ".dsl.yaml")))
                .model();
    }

    /** 列ごとの、画面での見え方。JSON の列は、型の名前が DB で違うため、PostgreSQL の方だけにある */
    private static Map<String, List<Object>> looks(DslModel model) {
        Map<String, List<Object>> result = new TreeMap<>();
        model.schemas()
                .get("sales")
                .tables()
                .forEach((table, definition) -> definition.columns().forEach((name, column) -> {
                    if (!name.equals("c_json")) {
                        result.put(
                                table + "." + name,
                                Arrays.asList(
                                        column.label(),
                                        column.formPart(),
                                        column.search(),
                                        column.list(),
                                        column.detail(),
                                        column.options()));
                    }
                }));
        return result;
    }

    @Test
    void 大きさの上限() {
        byte[] sample = SAMPLE.getBytes(StandardCharsets.UTF_8);
        byte[] exact = new byte[(int) MAX];
        java.util.Arrays.fill(exact, (byte) '\n');
        System.arraycopy(sample, 0, exact, 0, sample.length);
        assertThat(errors(exact)).isEmpty();
        assertThat(errors(new byte[(int) MAX + 1]))
                .containsExactly(
                        new DslError(Kind.SIZE_LIMIT, null, null, null, "dsl.limit.size", List.of("10485760")));
    }

    @Test
    void 一行の長さは_Unicode_の文字で数える() {
        String line = "#" + "😀".repeat(65_535);
        assertThat(errors(SAMPLE + line + "\n")).isEmpty();
        DslError error = only("version: 2\r\n\r\n" + line + "x\n" + line + "xx\n");
        assertThat(error)
                .isEqualTo(new DslError(Kind.SIZE_LIMIT, 3, 65_537, null, "dsl.limit.line", List.of("3", "65536")));
    }

    @Test
    void 文字コード() {
        assertThat(errors(new byte[] {'a', (byte) 0xC3, 0x28}).getFirst().messageKey())
                .isEqualTo("dsl.yaml.encoding");
        assertThat(errors("\uFEFF" + SAMPLE)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "version: 2\\n---\\nversion: 2\\n | SYNTAX | dsl.yaml.malformed",
                "a: 'x | SYNTAX | dsl.yaml.malformed",
                "? [a, b]\\n: 1\\n | SYNTAX | dsl.yaml.keyNotScalar",
                "version: 2\\nversion: 2\\n | DUPLICATE_KEY | dsl.key.duplicate",
                "version: !!int 2 | FORBIDDEN_TAG | dsl.tag.forbidden",
                "x: !!javax.script.ScriptEngineManager [] | FORBIDDEN_TAG | dsl.tag.forbidden",
                "label: !custom {ja: a, en: b} | FORBIDDEN_TAG | dsl.tag.forbidden",
                "a: &a [*a] | ALIAS_LIMIT | dsl.limit.recursiveAlias",
                "version: 1 | UNSUPPORTED_VERSION | dsl.version.first",
                "version: 2.0 | UNSUPPORTED_VERSION | dsl.version.unsupported",
                "version: \"2\" | UNSUPPORTED_VERSION | dsl.version.unsupported",
                "version: [2] | UNSUPPORTED_VERSION | dsl.version.unsupported",
                "version: | UNSUPPORTED_VERSION | dsl.version.missing",
                "menus: [] | UNSUPPORTED_VERSION | dsl.version.missing",
                "# 何もない | UNSUPPORTED_VERSION | dsl.version.missing",
                "version: 0x2 | SYNTAX | dsl.syntax.required dsl.syntax.required",
            })
    void 読めないものと版の違い(String content, Kind kind, String messageKeys) {
        List<DslError> errors = errors(content.replace("\\n", "\n"));
        assertThat(keys(errors)).isEqualTo(messageKeys);
        assertThat(errors).allMatch(error -> error.kind() == kind);
    }

    @Test
    void 重なったキーは_後の方の位置と場所を返す() {
        assertThat(only("version: 2\nversion: 2\n"))
                .isEqualTo(new DslError(Kind.DUPLICATE_KEY, 2, 1, "version", "dsl.key.duplicate", List.of("version")));
    }

    @Test
    void 深さと別名の上限() {
        assertThat(only("a: " + "[".repeat(49) + "]".repeat(49)).messageKey()).isEqualTo("dsl.version.missing");
        assertThat(only("a: " + "[".repeat(50) + "]".repeat(50)).kind()).isEqualTo(Kind.DEPTH_LIMIT);

        String alias = "a: &a [1]\nb: [" + "*a, ".repeat(100);
        assertThat(only(alias + "]").messageKey()).isEqualTo("dsl.version.missing");
        assertThat(only(alias + "*a]").messageKey()).isEqualTo("dsl.limit.alias");
        assertThat(only("a: &a x\nb: [" + "*a, ".repeat(1_000) + "]").messageKey())
                .isEqualTo("dsl.version.missing");

        String bomb = "a0: &a0 [x, x, x, x, x, x, x, x, x, x]\n"
                + IntStream.rangeClosed(1, 8)
                        .mapToObj(i -> "a" + i + ": &a" + i + " [" + ("*a" + (i - 1) + ", ").repeat(10) + "]\n")
                        .collect(Collectors.joining());
        assertThat(only(bomb).kind()).isEqualTo(Kind.ALIAS_LIMIT);
    }

    @Test
    void 書式の誤りは_すべて_場所を付けて返す() {
        List<DslError> errors = errors(SAMPLE.replaceFirst("view: false", "view: \"no\"")
                .replaceFirst("label: \\{ ja: 部署, en: dept_mst }", "url: jdbc:mysql://db.example.com/x"));
        assertThat(errors)
                .extracting(DslError::messageKey, DslError::path, DslError::arguments)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple(
                                "dsl.syntax.required", "schemas.sales.tables.dept_mst", List.of("label")),
                        // 知らない項目の値は、文言に入れない
                        org.assertj.core.groups.Tuple.tuple(
                                "dsl.syntax.unknownProperty", "schemas.sales.tables.dept_mst.url", List.of("url")),
                        org.assertj.core.groups.Tuple.tuple(
                                "dsl.syntax.type", "schemas.sales.tables.dept_mst.view", List.of("boolean", "no")));
        assertThat(errors).allMatch(error -> error.line() != null && error.column() != null);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "formPart: text | formPart: on | dsl.syntax.enum",
                "order: 1, | order: 0, | dsl.syntax.minimum",
                "type: required, origin: DB | type: required, value: 1, origin: DB | dsl.syntax.invalid",
                "length: 10 | length: 2147483648 | dsl.syntax.maximum",
                "operator: EQUALS | operator: null | dsl.syntax.enum",
                "primaryKey: [dept_code] | primaryKey: [\"\"] | dsl.syntax.minLength",
            })
    void 書式の決まり(String from, String to, String messageKeys) {
        assertThat(keys(changed(from, to))).isEqualTo(messageKeys);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "table: { schema: sales, name: dept_mst } | table: { schema: hr, name: dept_mst } "
                        + "| dsl.semantic.menu.unknownTable | menus.0.items.0.items.0.table",
                "table: { schema: sales, name: dept_mst } | items: [] "
                        + "| dsl.semantic.menu.empty | menus.0.items.0.items.0",
                "primaryKey: [dept_code] | primaryKey: [nope] "
                        + "| dsl.semantic.reference.unknownColumn | schemas.sales.tables.dept_mst.primaryKey.0",
                "referencedTable: dept_mst | referencedTable: nope "
                        + "| dsl.semantic.reference.unknownTable | "
                        + "schemas.sales.tables.emp_mst.foreignKeys.0.referencedTable",
                "formPart: text | formPart: select "
                        + "| dsl.semantic.options.mismatch | schemas.sales.tables.dept_mst.columns.dept_code.formPart",
                "value: \"2\" | value: \"1\" "
                        + "| dsl.semantic.options.duplicateValue | "
                        + "schemas.sales.tables.dept_mst.columns.kind.options.items.1.value",
                "\"^[A-Z0-9]+$\" | \"[\" "
                        + "| dsl.semantic.validation.invalidPattern | "
                        + "schemas.sales.tables.dept_mst.columns.dept_code.validations.2.value",
            })
    void 意味の決まり(String from, String to, String messageKey, String path) {
        List<DslError> errors = changed(from, to);
        assertThat(errors).hasSize(1);
        assertThat(errors.getFirst().kind()).isEqualTo(Kind.SEMANTIC);
        assertThat(errors.getFirst().messageKey()).isEqualTo(messageKey);
        assertThat(errors.getFirst().path()).isEqualTo(path);
        assertThat(errors.getFirst().line()).isPositive();
    }

    @Test
    void 意味の誤りは_すべて返す() {
        assertThat(keys(errors(SAMPLE.replaceFirst("primaryKey: \\[dept_code]", "primaryKey: [nope]")
                        .replaceFirst("name: emp_view", "name: gone")
                        .replaceFirst("order: 2", "order: 1"))))
                .isEqualTo("dsl.semantic.menu.unknownTable dsl.semantic.reference.unknownColumn"
                        + " dsl.semantic.list.duplicateOrder");
    }

    @Test
    void 下限と上限の逆転と_長すぎる正規表現() {
        String validations = "- { type: maxLength, value: 10, origin: DB }";
        assertThat(keys(changed(
                        validations, validations + "\n              - { type: minLength, value: 11, origin: MANUAL }")))
                .isEqualTo("dsl.semantic.validation.minLengthGreaterThanMaxLength");
        assertThat(keys(changed("\"^[A-Z0-9]+$\"", "\"" + "a".repeat(1_001) + "\"")))
                .isEqualTo("dsl.semantic.validation.patternTooLong");
        assertThat(changed("\"^[A-Z0-9]+$\"", "\"" + "a".repeat(1_000) + "\"")).isEmpty();
    }

    private static String menu(int depth) {
        String item = "{ label: { ja: a, en: a }, table: { schema: s, name: t } }";
        for (int i = 1; i < depth; i++) {
            item = "{ label: { ja: a, en: a }, items: [" + item + "] }";
        }
        return "version: 2\nmenus: [" + item + "]\nschemas: { s: { label: { ja: s, en: s }, tables: { t: { label: "
                + "{ ja: t, en: t }, view: false, primaryKey: [], foreignKeys: [], columns: { c: { label: { ja: c, en: c }, "
                + "dbType: { name: int, nullable: true }, formPart: number, search: { enabled: false, collapsed: false }, "
                + "list: { visible: false, sortable: false }, detail: { visible: true }, validations: [] } } } } } }\n";
    }

    @Test
    void メニューの深さは五段まで_起動時は深い枝を落とす() throws Exception {
        assertThat(errors(menu(5))).isEmpty();
        assertThat(only(menu(7)).path()).isEqualTo("menus.0.items.0.items.0.items.0.items.0.items.0");

        DslReader.Dsl applied = reader.readApplied(menu(7).getBytes(StandardCharsets.UTF_8));
        // 深すぎる枝を落とすと、上の見出しも何も持たなくなる
        assertThat(applied.model().menus()).isEmpty();
        assertThat(applied.droppedMenuItems()).isEqualTo(7);
    }

    @Test
    void 外を指す_JSON_Schema_は使えない() {
        assertThatThrownBy(() -> new DslValidator("{\"$ref\": \"http://127.0.0.1:1/dsl.json\"}"))
                .isInstanceOf(RuntimeException.class);
    }
}
