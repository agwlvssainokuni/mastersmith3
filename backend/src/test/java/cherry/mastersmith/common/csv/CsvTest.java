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
package cherry.mastersmith.common.csv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cherry.mastersmith.common.csv.CsvReader.MalformedCsvException;
import cherry.mastersmith.common.csv.CsvReader.Row;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;

/** CSV の読み書き（REC-040・REC-041）。 */
class CsvTest {

    private static byte[] write(List<List<String>> rows) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        CsvWriter csv = new CsvWriter(out);
        for (List<String> row : rows) {
            csv.row(row);
        }
        csv.flush();
        return out.toByteArray();
    }

    /** 何も書いていない欄は null にする */
    private static List<List<String>> read(byte[] content) throws CharacterCodingException, MalformedCsvException {
        CsvReader reader = new CsvReader(CsvReader.decode(content));
        List<List<String>> result = new ArrayList<>();
        for (Row row = reader.next(); row != null; row = reader.next()) {
            result.add(row.cells().stream()
                    .map(cell -> cell.blank() ? null : cell.text())
                    .toList());
        }
        return result;
    }

    private static List<List<String>> read(String text) throws CharacterCodingException, MalformedCsvException {
        return read(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void NULL_と空の文字を書き分ける() throws IOException {
        byte[] content = write(List.of(List.of("a", "b"), Arrays.asList(null, ""), List.of("x,\"y\"", "1\r\n2")));

        assertThat(new String(content, StandardCharsets.UTF_8))
                .isEqualTo("\uFEFFa,b\r\n,\"\"\r\n\"x,\"\"y\"\"\",\"1\r\n2\"\r\n");
    }

    @Provide
    Arbitrary<List<List<String>>> tables() {
        Arbitrary<String> value = Arbitraries.strings()
                .withChars(',', '"', '\r', '\n', ' ', 'a', '\'', 'あ', '表', '\t')
                .ofMaxLength(6)
                .injectNull(0.2);
        // すべてが NULL の行は、中身の無い行として読み飛ばされる
        return value.list()
                .ofSize(3)
                .filter(row -> row.stream().anyMatch(java.util.Objects::nonNull))
                .list()
                .ofMaxSize(5);
    }

    @Property(tries = 300)
    void 書いたものを読むと元に戻る(@ForAll("tables") List<List<String>> rows) throws Exception {
        assertThat(read(write(rows))).isEqualTo(rows);
    }

    @Test
    void 改行の種類と_文字コードを問わない() throws Exception {
        assertThat(read("a,b\n1,2\r3,4\r\n\n,,\n5,6"))
                .containsExactly(List.of("a", "b"), List.of("1", "2"), List.of("3", "4"), List.of("5", "6"));
        assertThat(read("名前,表示①\r\n".getBytes(Charset.forName("windows-31j")))).containsExactly(List.of("名前", "表示①"));
        assertThatThrownBy(() -> read("a,b".getBytes(StandardCharsets.UTF_16)))
                .isInstanceOf(CharacterCodingException.class);
    }

    @Test
    void 行の番号は_表計算ソフトの番号と同じになる() throws Exception {
        CsvReader reader = new CsvReader("a,b\n\"1\n1\",x\n\n2,y");

        assertThat(List.of(
                        reader.next().number(),
                        reader.next().number(),
                        reader.next().number()))
                .containsExactly(1, 2, 4);
        assertThat(reader.next()).isNull();
    }

    @Test
    void 引用符が正しくなければ_行を示して断る() {
        for (String text : List.of("a\n\"b", "a\n\"b\"c")) {
            assertThatThrownBy(() -> read(text))
                    .isInstanceOfSatisfying(
                            MalformedCsvException.class,
                            e -> assertThat(e.row()).isEqualTo(2));
        }
    }

    @Test
    void 数式として動く文字だけに_印を付ける() {
        assertThat(List.of("=1+1", "+1", "-1", "@a", "\t=1", "a=1", ""))
                .extracting(CsvWriter::guardFormula)
                .containsExactly("'=1+1", "'+1", "'-1", "'@a", "'\t=1", "a=1", "");
        assertThat(CsvWriter.guardFormula(null)).isNull();
    }
}
