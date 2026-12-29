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
package cherry.mastersmith.common.yaml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import cherry.mastersmith.common.error.ApiException;
import cherry.mastersmith.common.yaml.YamlReader.Problem;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.NotEmpty;

/** YAML の読み書き（PRM-030・PRM-031）。 */
class YamlTest {

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String write(Object name) {
        Map<String, Object> inline = new LinkedHashMap<>();
        inline.put("name", name);
        inline.put("flag", true);
        return YamlWriter.write(Map.of("items", List.of(new YamlWriter.Inline(inline))));
    }

    private static String readBack(String yaml) {
        YamlReader reader = new YamlReader();
        var items = reader.read(bytes(yaml), "items").entries("items", "name", "flag");
        reader.throwIfInvalid();
        assertThat(items.getFirst().bool("flag")).isTrue();
        return items.getFirst().text("name");
    }

    /** YAML で書ける文字だけにする（制御文字と、片方だけのサロゲートを除く） */
    private static String printable(String text) {
        StringBuilder result = new StringBuilder("x");
        text.codePoints()
                .filter(c -> c >= 0x20 && c != 0x7F && !(c >= 0x80 && c < 0xA0))
                .filter(c -> !(c >= 0xD800 && c < 0xE000) && c != 0xFFFE && c != 0xFFFF && c != 0xFEFF)
                .forEach(result::appendCodePoint);
        return result.substring(1);
    }

    @Property
    void どんな名前でも_書いて読むと元に戻る(@ForAll @NotEmpty String raw) {
        String name = printable(raw);
        if (!name.isEmpty()) {
            assertThat(readBack(write(name))).isEqualTo(name);
        }
    }

    @Example
    void 同じ物を2か所で使っても_別名にしない() {
        List<String> shared = List.of("x");
        assertThat(YamlWriter.write(new TreeMap<>(Map.of("a", shared, "b", shared))))
                .isEqualTo("a:\n  - x\nb:\n  - x\n");
    }

    @Example
    void 値と紛らわしい名前も_文字のまま戻る() {
        for (String name : List.of(
                "no",
                "true",
                "null",
                "~",
                "123",
                "1.5",
                "2026-12-27",
                "- a",
                "a: b",
                "#x",
                "{a}",
                "'",
                "\"",
                " x ",
                "商品マスタ")) {
            assertThat(readBack(write(name))).isEqualTo(name);
        }
    }

    @Example
    void 一行で書き_長くても折らない() {
        assertThat(write("a".repeat(500) + " " + "b".repeat(500)).lines()).hasSize(2);
        assertThat(write("sales")).isEqualTo("items:\n  - {name: sales, flag: true}\n");
    }

    private static List<Problem> problems(YamlReader reader) {
        ApiException e = catchThrowableOfType(ApiException.class, reader::throwIfInvalid);
        @SuppressWarnings("unchecked")
        List<Problem> problems = (List<Problem>) e.details().get("errors");
        return problems;
    }

    @Example
    void 読めない書き方は_行を付けて断る() {
        for (String text : List.of("a: [1", "a: 1\nb: ]", "a: 1\n---\nb: 2")) {
            YamlReader reader = new YamlReader();
            assertThat(reader.read(bytes(text), "a", "b")).as(text).isNull();
            assertThat(problems(reader))
                    .as(text)
                    .singleElement()
                    .extracting(Problem::reason)
                    .isEqualTo("MALFORMED");
        }
        // 別名は、中身が文字1つでも使えない
        YamlReader alias = new YamlReader();
        assertThat(alias.read(bytes("a: &x 1\nb: *x"), "a", "b")).isNull();
        assertThat(problems(alias)).containsExactly(new Problem("", 2, "NOT_ALLOWED"));
        YamlReader broken = new YamlReader();
        assertThat(broken.read(new byte[] {'a', (byte) 0xFF}, "a")).isNull();
        assertThat(problems(broken)).extracting(Problem::reason).containsExactly("INVALID_CHARACTER");
        YamlReader empty = new YamlReader();
        assertThat(empty.read(bytes(""), "a")).isNull();
        assertThat(problems(empty)).extracting(Problem::reason).containsExactly("REQUIRED");
    }

    @Example
    void 誤りは_場所と行を付けて最後まで集める() {
        YamlReader reader = new YamlReader();
        var root = reader.read(bytes("""
                unknown: 1
                items:
                  - name: a
                    flag: yes
                  - text
                  - name: [1]
                    name: b
                """), "items");
        for (var item : root.entries("items", "name", "flag")) {
            item.requiredText("name");
            item.bool("flag");
        }

        assertThat(problems(reader))
                .containsExactly(
                        new Problem("unknown", 1, "UNKNOWN_FIELD"),
                        new Problem("items[0].flag", 4, "INVALID_VALUE"),
                        new Problem("items[1]", 5, "INVALID_VALUE"),
                        new Problem("items[2].name", 6, "INVALID_VALUE"),
                        new Problem("items[2].name", 7, "DUPLICATE"));
    }
}
