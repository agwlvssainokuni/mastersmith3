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
package cherry.mastersmith.target.dialect;

import cherry.mastersmith.target.ValueType;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 対象DB の種類ごとの違い（REC-004）。違いはここだけに書く。 */
public interface Dialect {

    /** ドライバーに渡す URL。資格情報は入れない。 */
    String jdbcUrl(String host, int port, String database);

    /** いつも付けるパラメータ。設定（{@code MS_TARGET_PARAMETERS}）で指定したものより優先する。 */
    Map<String, String> fixedParameters();

    /** 接続を作ったときに1回だけ流す文。時刻の扱いを UTC にそろえる。 */
    String initialSql();

    /** 名前を引用符で囲む。 */
    default String quote(String identifier) {
        return '"' + identifier.replace("\"", "\"\"") + '"';
    }

    default String qualified(String schema, String table) {
        return quote(schema) + "." + quote(table);
    }

    /** 並べ替えの句。NULL は昇順で最後、降順で最初にそろえる（REC-002）。 */
    default String orderBy(String column, boolean ascending) {
        return column + (ascending ? " ASC NULLS LAST" : " DESC NULLS FIRST");
    }

    /** 時点を表す列（{@code DATETIME_TZ}）を読む。 */
    default OffsetDateTime readInstant(ResultSet rs, int index) throws SQLException {
        return rs.getObject(index, OffsetDateTime.class);
    }

    /** 値をバインドする。value は {@code ValueParser} が返した、NULL でない値。 */
    default void bind(PreparedStatement statement, int index, Object value) throws SQLException {
        switch (value) {
            case String text -> statement.setString(index, text);
            // PostgreSQL では、numeric で渡すと整数の列の索引が使われない
            case BigInteger integer
            when integer.bitLength() < Integer.SIZE -> statement.setInt(index, integer.intValue());
            case BigInteger integer
            when integer.bitLength() < Long.SIZE -> statement.setLong(index, integer.longValue());
            case BigInteger integer -> statement.setBigDecimal(index, new BigDecimal(integer));
            case BigDecimal decimal -> statement.setBigDecimal(index, decimal);
            case Boolean bool -> statement.setBoolean(index, bool);
            // 日付と時刻・UUID
            default -> statement.setObject(index, value);
        }
    }

    /** 書き込みのできないトランザクションを始める。終わりは、呼び出し元が必ず取り消す。 */
    default void beginReadOnly(Connection connection) throws SQLException {
        connection.setReadOnly(true);
        connection.setAutoCommit(false);
    }

    /** 行を少しずつ受け取る間も、対象DB の側で時間を区切らせる。トランザクションを始めた後に呼ぶ。 */
    void limitTime(Connection connection, Duration limit) throws SQLException;

    /** 文字として比べるときの、列の式。文字の型でないもの（PostgreSQL の列挙型など）は、文字に直す。 */
    default String textOperand(String quotedColumn, String typeName) {
        return quotedColumn;
    }

    /** 文字に直す式。数や UUID の列を、一部の文字で探すときに使う。 */
    String castToText(String expression);

    /** 行を少しずつ受け取るための、{@code setFetchSize} の値。全部をメモリに載せないようにする。 */
    default int streamingFetchSize() {
        return 500;
    }

    /** 対象DB の文言。どの列の問題かを探すためだけに使い、外には出さない。 */
    default String errorMessage(SQLException e) {
        return String.valueOf(e.getMessage());
    }

    /** 書き込みを断られた理由。値や構造のせいでなければ空。 */
    default Optional<WriteFailure> classifyWriteFailure(SQLException e) {
        String state = sqlState(e);
        return switch (state) {
            case "23505" -> Optional.of(WriteFailure.DUPLICATE);
            case "23502" -> Optional.of(WriteFailure.NOT_NULL);
            case "42501" -> Optional.of(WriteFailure.DENIED_BY_DATABASE);
            default ->
                state.startsWith("22") || state.startsWith("23") || state.equals("45000")
                        ? Optional.of(WriteFailure.VALUE_REJECTED)
                        : Optional.empty();
        };
    }

    /** 参照先が無いことと、参照されていることが、同じ番号になる DB で、制約を持つテーブルの名前。分からなければ空 */
    default Optional<String> violatedTable(SQLException e) {
        return Optional.empty();
    }

    /** 列を1つも書かない {@code INSERT} の、表の名前から後ろ */
    default String emptyInsert() {
        return " DEFAULT VALUES";
    }

    /**
     * 型の分類を決める。
     *
     * @param baseName 小文字にして、かっこの中と {@code unsigned} を除いた型の名前
     * @param length かっこの中の1つ目の数。無ければ null
     * @param booleanInput 入力部品が真偽のものか
     */
    ValueType classify(String baseName, Integer length, boolean booleanInput);

    /** 整数の列が、符号なしかもしれないか。型の名前に {@code unsigned} の無い古い DSL のため、広い範囲で受ける。 */
    boolean maybeUnsigned();

    /** 秒の小数の桁の既定 */
    int defaultFractionDigits();

    /** 値の一致で比べられない型。主キーや条件に使えない。 */
    Set<String> incomparableTypes();

    /** テーブルとビューを読む文。列は、名前・ビューなら 1・コメント。引数はスキーマの名前1つ */
    String tablesSql();

    /**
     * 列を読む文。列は、テーブル・名前・型の名前・長さ・精度（日時では秒の小数の桁）・小数の桁・NULL を許すなら 1・値を書かなくても
     * DB が決めるなら 1・コメント・型の全体の表記。テーブルごとに、定義の順に並ぶ。
     */
    String columnsSql();

    /** 主キーを読む文。列は、テーブル・制約の名前・列。キーの中の順に並ぶ。 */
    String primaryKeysSql();

    /** 同じスキーマを参照する外部キーを読む文。列は、テーブル・制約の名前・列・参照先のテーブル・参照先の列。キーの中の順に並ぶ。 */
    String foreignKeysSql();

    static String sqlState(SQLException e) {
        return e.getSQLState() == null ? "" : e.getSQLState();
    }
}
