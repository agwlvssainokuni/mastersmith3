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

import cherry.mastersmith.common.csv.CsvReader.Cell;
import cherry.mastersmith.common.csv.CsvReader.Row;
import cherry.mastersmith.common.error.FieldError;
import cherry.mastersmith.record.RecordChanges.Change;
import cherry.mastersmith.record.RecordChanges.Operation;
import cherry.mastersmith.target.TargetDatabase;
import cherry.mastersmith.target.ValueType;
import cherry.mastersmith.target.value.ValueParser;
import cherry.mastersmith.target.value.ValueReader;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** CSV の行を、対象DB の今の行と照らして、変更に直す（REC-041）。誤りは途中で止めずに集める。 */
final class CsvChanges {

    /** @param line 1 から数えた CSV の行 @param location 列の名前。行の全体のことなら空 */
    record Problem(String location, Integer line, String reason) {}

    /** @param base 変える行の、今の値。追加なら null */
    record Planned(int line, RecordRow base, Change change) {}

    /** 主キーの行が無く、行を追加することもできない */
    private static final String CANNOT_CREATE = "CANNOT_CREATE";

    private static final int CHUNK = 500;
    private static final int MAX_NAME = 100;

    private static final Set<ValueType> TIMES = EnumSet.of(ValueType.DATE, ValueType.DATETIME, ValueType.DATETIME_TZ);
    private static final Pattern DATE = Pattern.compile("([0-9]{4})[/-]([0-9]{1,2})[/-]([0-9]{1,2})");
    private static final Pattern DATE_TIME = Pattern.compile(DATE.pattern() + "[ T]([0-9]{1,2}:[0-9]{2}.*)");
    private static final Pattern HOUR = Pattern.compile("[0-9]:.*");

    /** @param key 主キーの値。作る行では null */
    private record Line(Row row, RecordKey key) {}

    private final RecordTable table;
    private final List<Problem> problems = new ArrayList<>();
    private final List<Planned> planned = new ArrayList<>();
    /** CSV の列の順。使わない列は null */
    private final List<RecordColumn> header = new ArrayList<>();

    private final List<Line> lines = new ArrayList<>();
    private final Set<List<Object>> keys = new HashSet<>();
    /** CSV に主キーの列があるか */
    private boolean keyed;

    private int unchanged;

    CsvChanges(RecordTable table) {
        this.table = table;
    }

    List<Problem> problems() {
        return problems;
    }

    List<Planned> planned() {
        return planned;
    }

    int unchanged() {
        return unchanged;
    }

    int lineCount() {
        return lines.size();
    }

    private void problem(int line, String location, String reason) {
        problems.add(new Problem(location, line, reason));
    }

    /** 1行目の列の名前で、対応を決める。 */
    void header(Row row) {
        Set<String> names = new HashSet<>();
        for (Cell cell : row.cells()) {
            String name = cell.text().strip();
            // 出力に入らない列は、知らない列と同じ扱いにする
            RecordColumn column =
                    table.column(name).filter(RecordColumn::exported).orElse(null);
            if (column == null) {
                if (!name.isEmpty()) {
                    problem(
                            row.number(),
                            name.substring(0, Math.min(name.length(), MAX_NAME)),
                            FieldError.UNKNOWN_FIELD);
                }
            } else if (!names.add(name)) {
                problem(row.number(), name, FieldError.DUPLICATE);
            }
            header.add(column);
        }
        List<String> keyNames =
                table.primaryKey().stream().map(RecordColumn::name).toList();
        keyed = names.stream().anyMatch(keyNames::contains);
        if (keyed) {
            keyNames.stream()
                    .filter(name -> !names.contains(name))
                    .forEach(name -> problem(row.number(), name, FieldError.REQUIRED));
        }
    }

    /** 値の行を1つ読み、主キーを確かめる。対象DB とはまだ照らさない。 */
    void line(Row row) {
        for (int i = 0; i < row.cells().size(); i++) {
            // 名前の無い列には、値も無いはず
            if ((i >= header.size() || header.get(i) == null)
                    && !row.cells().get(i).blank()) {
                problem(row.number(), "", FieldError.MALFORMED);
                return;
            }
        }
        if (!keyed
                || table.primaryKey().stream()
                        .allMatch(column -> cellOf(row, column.name()).blank())) {
            // 主キーが無ければ、作る行になる
            lines.add(new Line(row, null));
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>();
        boolean valid = true;
        for (RecordColumn column : table.primaryKey()) {
            ValueParser.Result parsed = ValueParser.parseKey(column.type(), textOf(column, cellOf(row, column.name())));
            if (parsed.value() == null) {
                problem(row.number(), column.name(), parsed.reason() == null ? FieldError.REQUIRED : parsed.reason());
                valid = false;
            }
            values.put(column.name(), parsed.value());
        }
        RecordKey key = new RecordKey(values);
        if (valid && !keys.add(key.identity(table))) {
            problem(row.number(), table.primaryKey().getFirst().name(), FieldError.DUPLICATE);
            valid = false;
        }
        if (valid) {
            lines.add(new Line(row, key));
        } else {
            checkOthers(row);
        }
    }

    /** 主キーに誤りがあって対象DB と照らせない行でも、値の形の誤りは一緒に知らせる。 */
    private void checkOthers(Row row) {
        for (int i = 0; i < header.size(); i++) {
            RecordColumn column = header.get(i);
            Cell cell = row.cell(i);
            if (column == null || column.primaryKey() || column.create() != null || cell.blank()) {
                continue;
            }
            ValueParser.Result parsed = ValueParser.parse(column.type(), textOf(column, cell));
            if (!parsed.isValid()) {
                problem(row.number(), column.name(), parsed.reason());
            }
        }
    }

    private Cell cellOf(Row row, String name) {
        for (int i = 0; i < header.size(); i++) {
            if (header.get(i) != null && header.get(i).name().equals(name)) {
                return row.cell(i);
            }
        }
        throw new IllegalStateException(name);
    }

    /** 対象DB の今の行と照らす。 */
    void compare(TargetDatabase database, Connection connection) throws SQLException {
        for (int from = 0; from < lines.size(); from += CHUNK) {
            List<Line> chunk = lines.subList(from, Math.min(from + CHUNK, lines.size()));
            Map<List<Object>, RecordRow> rows = find(database, connection, chunk);
            for (Line line : chunk) {
                RecordRow row = line.key() == null ? null : rows.get(line.key().identity(table));
                if (row == null) {
                    create(line.row());
                } else {
                    update(line.row(), row);
                }
            }
        }
        validate();
    }

    private Map<List<Object>, RecordRow> find(TargetDatabase database, Connection connection, List<Line> chunk)
            throws SQLException {
        Sql sql = new Sql().append("SELECT " + RecordRow.select(table) + " FROM " + table.sqlName());
        String separator = " WHERE ";
        for (Line line : chunk) {
            if (line.key() != null) {
                sql.append(separator).append(line.key().condition(table.dialect()));
                separator = " OR ";
            }
        }
        Map<List<Object>, RecordRow> result = new HashMap<>();
        if (separator.equals(" WHERE ")) {
            return result;
        }
        try (PreparedStatement statement = sql.prepare(database, connection);
                ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                RecordRow row = RecordRow.read(rs, table);
                RecordKey key = RecordKey.parse(table, row.key(), new ArrayList<>());
                result.put(key.identity(table), row);
            }
        }
        return result;
    }

    private void update(Row row, RecordRow current) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            RecordColumn column = header.get(i);
            if (column == null || column.primaryKey()) {
                continue;
            }
            Cell cell = row.cell(i);
            String now = current.values().get(column.name());
            String text = textOf(column, cell);
            // 表計算ソフトは "" を何も書いていない欄に変えるため、どちらの空かは見分けられない
            if (same(column, now, text) || (cell.blank() && "".equals(now))) {
                continue;
            }
            if (column.update() != null) {
                problem(row.number(), column.name(), FieldError.NOT_ALLOWED);
                continue;
            }
            values.put(column.name(), blankAsEmpty(column, cell) ? "" : canonical(column, text));
        }
        if (values.isEmpty()) {
            unchanged++;
        } else {
            planned.add(new Planned(
                    row.number(), current, new Change(Operation.UPDATE, current.key(), current.rowVersion(), values)));
        }
    }

    private void create(Row row) {
        if (table.access().create() != null) {
            problem(row.number(), "", CANNOT_CREATE);
            return;
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            RecordColumn column = header.get(i);
            if (column == null) {
                continue;
            }
            Cell cell = row.cell(i);
            if (column.create() != null) {
                if (!cell.blank()) {
                    problem(row.number(), column.name(), FieldError.NOT_ALLOWED);
                }
            } else if (!cell.blank()) {
                values.put(column.name(), canonical(column, textOf(column, cell)));
            } else if (column.nullable()) {
                values.put(column.name(), null);
            } else if (column.required() && blankAsEmpty(column, cell)) {
                values.put(column.name(), "");
            }
            // 残りは、NULL にできずDSL で必須でない列。書かずに、DB に任せる
        }
        planned.add(new Planned(row.number(), null, new Change(Operation.CREATE, null, null, values)));
    }

    private static boolean blankAsEmpty(RecordColumn column, Cell cell) {
        return cell.blank() && column.valueType() == ValueType.STRING && !column.nullable();
    }

    /** 画面からの反映と同じ決まりで、値を確かめる。 */
    private void validate() {
        List<Change> changes = planned.stream().map(Planned::change).toList();
        for (RecordChanges.RowError error : RecordChanges.check(table, changes).errors()) {
            problem(planned.get(error.index()).line(), Objects.requireNonNullElse(error.column(), ""), error.reason());
        }
    }

    private static boolean same(RecordColumn column, String now, String text) {
        if (Objects.equals(now, text)) {
            return true;
        }
        if (now == null || text == null) {
            return false;
        }
        Object a = ValueParser.parse(column.type(), now).value();
        Object b = ValueParser.parse(column.type(), text).value();
        if (a == null && b == null && TIMES.contains(column.valueType())) {
            // 0000-00-00 00:00:00 のような、日時として読めない値。間の書き方だけが変わっている
            return now.replace('T', ' ').equals(text.replace('T', ' '));
        }
        return a != null && b != null && ValueParser.same(a, b);
    }

    /** いつもの形（REC-003）に直す。読めない値は、誤りとして後で見つかるので、そのまま返す。 */
    private static String canonical(RecordColumn column, String text) {
        Object value = ValueParser.parse(column.type(), text).value();
        return value == null ? text : ValueReader.format(value);
    }

    /** 欄の値。表計算ソフトが書き換えた形は、元の形に戻す。NULL なら null */
    private static String textOf(RecordColumn column, Cell cell) {
        if (cell.blank()) {
            return null;
        }
        if (column.valueType() == ValueType.STRING || column.valueType() == ValueType.OTHER) {
            return cell.text();
        }
        String text = cell.text().strip();
        if (text.isEmpty()) {
            return null;
        }
        return switch (column.valueType()) {
            case BOOLEAN -> text.toLowerCase(Locale.ROOT);
            case DATE -> {
                Matcher date = DATE.matcher(text);
                yield date.matches() ? dateOf(date) : text;
            }
            case DATETIME, DATETIME_TZ -> {
                Matcher dateTime = DATE_TIME.matcher(text);
                yield dateTime.matches() ? dateOf(dateTime) + "T" + timeOf(dateTime.group(4)) : text;
            }
            case TIME -> timeOf(text);
            default -> text;
        };
    }

    private static String dateOf(Matcher date) {
        return "%s-%2s-%2s"
                .formatted(date.group(1), date.group(2), date.group(3))
                .replace(' ', '0');
    }

    private static String timeOf(String text) {
        return HOUR.matcher(text).matches() ? "0" + text : text;
    }
}
