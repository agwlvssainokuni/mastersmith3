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
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class MySqlDialect implements Dialect {

    @Override
    public String jdbcUrl(String host, int port, String database) {
        return "jdbc:mysql://" + host + ":" + port + "/" + database;
    }

    @Override
    public Map<String, String> fixedParameters() {
        return Map.of(
                "connectTimeout", "5000",
                "connectionTimeZone", "UTC",
                "forceConnectionTimeZoneToSession", "true",
                "allowLoadLocalInfile", "false",
                "allowMultiQueries", "false",
                // 値の変わらない更新も1行と数える（REC-024 の行数の確かめ）
                "useAffectedRows", "false",
                "yearIsDateType", "false");
    }

    /** 引用符や {@code \\} の意味を変えるモードと、それを含むモード */
    private static final List<String> SYNTAX_MODES =
            List.of("ANSI_QUOTES", "NO_BACKSLASH_ESCAPES", "ANSI", "DB2", "MAXDB", "MSSQL", "ORACLE", "POSTGRESQL");

    /** 長すぎる値などを、黙って切り詰めて入れさせない。また、引用符と {@code \\} の意味を、いつも既定のものにする。 */
    @Override
    public String initialSql() {
        String modes = "CONCAT(',', @@sql_mode, ',STRICT_ALL_TABLES,')";
        for (String mode : SYNTAX_MODES) {
            modes = "REPLACE(" + modes + ", '," + mode + ",', ',')";
        }
        return "SET time_zone = '+00:00', sql_mode = TRIM(BOTH ',' FROM " + modes + ")";
    }

    /** MariaDB のドライバーの {@code setReadOnly} は、サーバーに伝わらないことがある。 */
    @Override
    public void beginReadOnly(Connection connection) throws SQLException {
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            statement.execute("START TRANSACTION READ ONLY");
        }
    }

    @Override
    public String quote(String identifier) {
        return '`' + identifier.replace("`", "``") + '`';
    }

    @Override
    public String orderBy(String column, boolean ascending) {
        // NULLS LAST が無いため、「NULL か」を先に並べる
        return ascending ? column + " IS NULL, " + column + " ASC" : column + " IS NOT NULL, " + column + " DESC";
    }

    /**
     * {@code OffsetDateTime} で受け取らない。MariaDB のドライバーは、このアプリが動くマシンのタイムゾーンの時刻とみなして返す。
     * セッションを UTC にそろえてあるので、日時をそのまま読んで UTC とみなす。
     */
    @Override
    public OffsetDateTime readInstant(ResultSet rs, int index) throws SQLException {
        LocalDateTime value = rs.getObject(index, LocalDateTime.class);
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }

    @Override
    public void bind(PreparedStatement statement, int index, Object value) throws SQLException {
        switch (value) {
            // 読むときと同じ理由で、UTC の日時として渡す
            case OffsetDateTime instant ->
                statement.setObject(
                        index, instant.withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime());
            case UUID uuid -> statement.setString(index, uuid.toString());
            default -> Dialect.super.bind(statement, index, value);
        }
    }

    @Override
    public void limitTime(Connection connection, Duration limit) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET SESSION max_execution_time = " + limit.toMillis());
        }
    }

    @Override
    public String castToText(String expression) {
        return "CAST(" + expression + " AS CHAR)";
    }

    /** Connector/J は、この値のときだけ1行ずつ受け取る。 */
    @Override
    public int streamingFetchSize() {
        return Integer.MIN_VALUE;
    }

    @Override
    public Optional<WriteFailure> classifyWriteFailure(SQLException e) {
        return switch (e.getErrorCode()) {
            case 1062, 1586 -> Optional.of(WriteFailure.DUPLICATE);
            case 1216, 1452 -> Optional.of(WriteFailure.REFERENCE_NOT_FOUND);
            case 1217, 1451 -> Optional.of(WriteFailure.REFERENCED);
            case 1048, 1364 -> Optional.of(WriteFailure.NOT_NULL);
            case 1142, 1143, 1290 -> Optional.of(WriteFailure.DENIED_BY_DATABASE);
            // CHECK 制約、長さ・範囲・形の誤り、計算で決まる列、トリガーの SIGNAL
            case 3819, 4025, 1264, 1265, 1292, 1366, 1406, 1411, 1525, 1644, 1906, 3105 ->
                Optional.of(WriteFailure.VALUE_REJECTED);
            default -> Dialect.super.classifyWriteFailure(e);
        };
    }

    @Override
    public String emptyInsert() {
        return " () VALUES ()";
    }

    @Override
    public ValueType classify(String baseName, Integer length, boolean booleanInput) {
        return switch (baseName) {
            case "boolean", "bool" -> ValueType.BOOLEAN;
            case "tinyint" -> booleanInput || Integer.valueOf(1).equals(length) ? ValueType.BOOLEAN : ValueType.INTEGER;
            case "bit" -> length == null || length == 1 ? ValueType.BOOLEAN : ValueType.BINARY;
            case "smallint", "mediumint", "int", "integer", "bigint", "year" -> ValueType.INTEGER;
            case "decimal", "dec", "fixed", "numeric", "float", "double", "double precision", "real" ->
                ValueType.DECIMAL;
            case "char",
                    "varchar",
                    "nchar",
                    "nvarchar",
                    "character",
                    "character varying",
                    "tinytext",
                    "text",
                    "mediumtext",
                    "longtext",
                    "clob",
                    "enum" -> ValueType.STRING;
            case "date" -> ValueType.DATE;
            case "time" -> ValueType.TIME;
            case "datetime" -> ValueType.DATETIME;
            case "timestamp" -> ValueType.DATETIME_TZ;
            case "uuid" -> ValueType.UUID;
            case "binary",
                    "varbinary",
                    "tinyblob",
                    "blob",
                    "mediumblob",
                    "longblob",
                    "geometry",
                    "point",
                    "linestring",
                    "polygon",
                    "multipoint",
                    "multilinestring",
                    "multipolygon",
                    "geometrycollection",
                    "geomcollection",
                    "vector" -> ValueType.BINARY;
            default -> ValueType.OTHER;
        };
    }

    @Override
    public boolean maybeUnsigned() {
        return true;
    }

    @Override
    public int defaultFractionDigits() {
        return 0;
    }

    @Override
    public Set<String> incomparableTypes() {
        return Set.of("json");
    }

    @Override
    public String tablesSql() {
        return """
                SELECT TABLE_NAME,
                       CASE WHEN TABLE_TYPE = 'VIEW' THEN 1 ELSE 0 END,
                       CASE WHEN TABLE_TYPE = 'VIEW' THEN NULL ELSE TABLE_COMMENT END
                  FROM information_schema.TABLES
                 WHERE TABLE_SCHEMA = ?
                   AND TABLE_TYPE IN ('BASE TABLE', 'SYSTEM VERSIONED', 'VIEW')
                """;
    }

    @Override
    public String columnsSql() {
        return """
                SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE,
                       CHARACTER_MAXIMUM_LENGTH, COALESCE(NUMERIC_PRECISION, DATETIME_PRECISION), NUMERIC_SCALE,
                       CASE WHEN IS_NULLABLE = 'YES' THEN 1 ELSE 0 END,
                       CASE WHEN COLUMN_DEFAULT IS NOT NULL OR EXTRA LIKE '%auto_increment%'
                              OR EXTRA LIKE '%GENERATED%' THEN 1 ELSE 0 END,
                       COLUMN_COMMENT, COLUMN_TYPE
                  FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = ?
                 ORDER BY TABLE_NAME, ORDINAL_POSITION
                """;
    }

    @Override
    public String primaryKeysSql() {
        return """
                SELECT TABLE_NAME, CONSTRAINT_NAME, COLUMN_NAME
                  FROM information_schema.KEY_COLUMN_USAGE
                 WHERE TABLE_SCHEMA = ?
                   AND CONSTRAINT_NAME = 'PRIMARY'
                 ORDER BY TABLE_NAME, ORDINAL_POSITION
                """;
    }

    @Override
    public String foreignKeysSql() {
        return """
                SELECT TABLE_NAME, CONSTRAINT_NAME, COLUMN_NAME, REFERENCED_TABLE_NAME, REFERENCED_COLUMN_NAME
                  FROM information_schema.KEY_COLUMN_USAGE
                 WHERE TABLE_SCHEMA = ?
                   AND REFERENCED_TABLE_SCHEMA = TABLE_SCHEMA
                 ORDER BY TABLE_NAME, CONSTRAINT_NAME, ORDINAL_POSITION
                """;
    }
}
