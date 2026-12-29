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

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** CSV を1行ずつ読む（REC-041）。何も書いていない欄と、{@code ""} を区別する。 */
public final class CsvReader {

    /** @param quoted 引用符で囲んであったか */
    public record Cell(String text, boolean quoted) {

        private static final Cell BLANK = new Cell("", false);

        /** 何も書いていない欄か */
        public boolean blank() {
            return !quoted && text.isEmpty();
        }
    }

    /** @param number 1 から数えた行。値の中の改行は数えない（表計算ソフトの行の番号と同じ） */
    public record Row(int number, List<Cell> cells) {

        /** 足りない欄は、何も書いていないものとみなす。 */
        public Cell cell(int index) {
            return index < cells.size() ? cells.get(index) : Cell.BLANK;
        }

        boolean empty() {
            return cells.stream().allMatch(Cell::blank);
        }
    }

    /** 書き方が正しくなく、続きを読めない */
    public static final class MalformedCsvException extends Exception {

        private static final long serialVersionUID = 1L;

        private final int row;

        private MalformedCsvException(int row) {
            super("row " + row);
            this.row = row;
        }

        public int row() {
            return row;
        }
    }

    private static final char END = '\uFFFF';

    private final String text;
    private int position;
    private int number;

    public CsvReader(String text) {
        this.text = text;
    }

    /** UTF-8 として正しければ UTF-8、そうでなければ Shift_JIS（Windows-31J）として読む。 */
    public static String decode(byte[] content) throws CharacterCodingException {
        String decoded;
        try {
            decoded = decode(content, StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            decoded = decode(content, Charset.forName("windows-31j"));
        }
        return decoded.startsWith("\uFEFF") ? decoded.substring(1) : decoded;
    }

    private static String decode(byte[] content, Charset charset) throws CharacterCodingException {
        return charset.newDecoder().decode(ByteBuffer.wrap(content)).toString();
    }

    /** @return 次の行。中身の無い行は飛ばす。終わりなら null */
    public Row next() throws MalformedCsvException {
        while (position < text.length()) {
            number++;
            Row row = new Row(number, cells());
            if (!row.empty()) {
                return row;
            }
        }
        return null;
    }

    private char peek() {
        return position < text.length() ? text.charAt(position) : END;
    }

    private boolean atRowEnd() {
        return position >= text.length() || peek() == '\r' || peek() == '\n';
    }

    private List<Cell> cells() throws MalformedCsvException {
        List<Cell> cells = new ArrayList<>();
        while (true) {
            cells.add(peek() == '"' ? quoted() : plain());
            if (atRowEnd()) {
                break;
            }
            if (peek() != ',') {
                // 閉じた引用符の後ろに、文字が続いている
                throw new MalformedCsvException(number);
            }
            position++;
        }
        if (peek() == '\r') {
            position++;
        }
        if (peek() == '\n') {
            position++;
        }
        return cells;
    }

    private Cell plain() {
        int start = position;
        while (!atRowEnd() && peek() != ',') {
            position++;
        }
        return start == position ? Cell.BLANK : new Cell(text.substring(start, position), false);
    }

    private Cell quoted() throws MalformedCsvException {
        StringBuilder value = new StringBuilder();
        position++;
        while (true) {
            int quote = text.indexOf('"', position);
            if (quote < 0) {
                throw new MalformedCsvException(number);
            }
            value.append(text, position, quote);
            position = quote + 1;
            if (peek() != '"') {
                return new Cell(value.toString(), true);
            }
            value.append('"');
            position++;
        }
    }
}
