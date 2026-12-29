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

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** CSV を書く（REC-040）。UTF-8（BOM つき）・CRLF。NULL は何も書かず、空の文字は {@code ""} と書く。 */
public final class CsvWriter {

    private final Writer out;

    public CsvWriter(OutputStream stream) throws IOException {
        out = new BufferedWriter(new OutputStreamWriter(stream, StandardCharsets.UTF_8));
        out.write('\uFEFF');
    }

    public void row(List<String> values) throws IOException {
        String separator = "";
        for (String value : values) {
            out.write(separator);
            if (value != null) {
                out.write(cell(value));
            }
            separator = ",";
        }
        out.write("\r\n");
    }

    private static String cell(String value) {
        boolean quote = value.isEmpty()
                || value.chars().anyMatch(c -> c == ',' || c == '"' || c == '\r' || c == '\n')
                // 前後の空白を、読む側のソフトに落とさせない
                || value.charAt(0) <= ' '
                || value.charAt(value.length() - 1) <= ' ';
        return quote ? '"' + value.replace("\"", "\"\"") + '"' : value;
    }

    /** 表計算ソフトが数式として動かす文字の先頭に、{@code '} を付ける。 */
    public static String guardFormula(String value) {
        return value != null && !value.isEmpty() && "=+-@\t\r".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
    }

    public void flush() throws IOException {
        out.flush();
    }
}
