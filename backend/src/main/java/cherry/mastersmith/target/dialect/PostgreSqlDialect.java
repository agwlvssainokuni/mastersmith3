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
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

public class PostgreSqlDialect implements Dialect {

    private static final Set<String> TEXT_TYPES =
            Set.of("varchar", "character varying", "text", "bpchar", "char", "character", "name", "citext");

    @Override
    public String jdbcUrl(String host, int port, String database) {
        return "jdbc:postgresql://" + host + ":" + port + "/" + database;
    }

    @Override
    public Map<String, String> fixedParameters() {
        return Map.of(
                // 文字で渡した値を、列の型（uuid・列挙型など）に合わせてサーバーに変換させる
                "stringtype", "unspecified",
                "connectTimeout", "5",
                "ApplicationName", "mastersmith",
                // 読み取り専用を、トランザクションだけでなく、接続の間ずっと効かせる
                "readOnlyMode", "always");
    }

    @Override
    public String initialSql() {
        // 2つ目は既定の値だが、対象DB の設定で変えられていると、文字の中の \\ の意味が変わる
        return "SET TIME ZONE 'UTC'; SET standard_conforming_strings = on";
    }

    @Override
    public String errorMessage(SQLException e) {
        ServerErrorMessage server = serverError(e);
        if (server == null) {
            return String.valueOf(e.getMessage());
        }
        // 制約の名前と列の名前は、文言とは別に渡される
        return server.getMessage() + " " + server.getConstraint() + " " + server.getColumn();
    }

    private static ServerErrorMessage serverError(SQLException e) {
        return e instanceof PSQLException postgres ? postgres.getServerErrorMessage() : null;
    }

    /** 続きの行を取り出すたびに、数え直される。全体は、受け取る側で数える。 */
    @Override
    public void limitTime(Connection connection, Duration limit) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET LOCAL statement_timeout = " + limit.toMillis());
        }
    }

    @Override
    public String textOperand(String quotedColumn, String typeName) {
        return TEXT_TYPES.contains(typeName) ? quotedColumn : castToText(quotedColumn);
    }

    @Override
    public String castToText(String expression) {
        return "CAST(" + expression + " AS TEXT)";
    }

    @Override
    public Optional<WriteFailure> classifyWriteFailure(SQLException e) {
        String state = Dialect.sqlState(e);
        return switch (state) {
            // ON DELETE RESTRICT（PostgreSQL 18 から）
            case "23001" -> Optional.of(WriteFailure.REFERENCED);
            // 参照する側とされる側で、同じ番号になる。どちらかは、呼び出し元が操作と制約の持ち主で決める
            case "23503" -> Optional.of(WriteFailure.REFERENCE_NOT_FOUND);
            // トリガーの RAISE EXCEPTION と、計算で決まる列への書き込み
            case "P0001", "428C9" -> Optional.of(WriteFailure.VALUE_REJECTED);
            default -> Dialect.super.classifyWriteFailure(e);
        };
    }

    @Override
    public Optional<String> violatedTable(SQLException e) {
        ServerErrorMessage server = serverError(e);
        return server == null ? Optional.empty() : Optional.ofNullable(server.getTable());
    }

    @Override
    public ValueType classify(String baseName, Integer length, boolean booleanInput) {
        return switch (baseName) {
            case "bool", "boolean" -> ValueType.BOOLEAN;
            case "int2", "int4", "int8", "smallint", "integer", "int", "bigint", "smallserial", "serial", "bigserial" ->
                ValueType.INTEGER;
            case "numeric", "decimal", "float4", "float8", "real", "double precision" -> ValueType.DECIMAL;
            case "varchar",
                    "character varying",
                    "bpchar",
                    "char",
                    "character",
                    "nchar",
                    "nvarchar",
                    "text",
                    "name",
                    "citext" -> ValueType.STRING;
            case "date" -> ValueType.DATE;
            case "time", "time without time zone" -> ValueType.TIME;
            case "timestamp", "timestamp without time zone" -> ValueType.DATETIME;
            case "timestamptz", "timestamp with time zone" -> ValueType.DATETIME_TZ;
            case "timetz", "time with time zone" -> ValueType.TIME_TZ;
            case "uuid" -> ValueType.UUID;
            case "bytea" -> ValueType.BINARY;
            default -> ValueType.OTHER;
        };
    }

    @Override
    public boolean maybeUnsigned() {
        return false;
    }

    @Override
    public int defaultFractionDigits() {
        return 6;
    }

    @Override
    public Set<String> incomparableTypes() {
        return Set.of("json", "xml", "point", "line", "lseg", "box", "path", "polygon", "circle");
    }

    @Override
    public String tablesSql() {
        return """
                SELECT c.relname,
                       CASE WHEN c.relkind = 'v' THEN 1 ELSE 0 END,
                       pg_catalog.obj_description(c.oid, 'pg_class')
                  FROM information_schema.tables t
                  JOIN pg_catalog.pg_namespace n ON n.nspname = t.table_schema
                  JOIN pg_catalog.pg_class c ON c.relnamespace = n.oid AND c.relname = t.table_name
                 WHERE n.nspname = ?
                   AND c.relkind IN ('r', 'p', 'v')
                   AND NOT c.relispartition
                """;
    }

    @Override
    public String columnsSql() {
        return """
                SELECT col.table_name, col.column_name, col.udt_name,
                       col.character_maximum_length, COALESCE(col.numeric_precision, col.datetime_precision),
                       col.numeric_scale,
                       CASE WHEN col.is_nullable = 'YES' THEN 1 ELSE 0 END,
                       CASE WHEN col.column_default IS NOT NULL OR col.is_identity = 'YES'
                              OR col.is_generated = 'ALWAYS' THEN 1 ELSE 0 END,
                       pg_catalog.col_description(c.oid, CAST(col.ordinal_position AS integer)),
                       CAST(NULL AS varchar)
                  FROM information_schema.columns col
                  JOIN pg_catalog.pg_namespace n ON n.nspname = col.table_schema
                  JOIN pg_catalog.pg_class c ON c.relnamespace = n.oid AND c.relname = col.table_name
                 WHERE n.nspname = ?
                 ORDER BY col.table_name, col.ordinal_position
                """;
    }

    /** {@code information_schema} は、読むだけの利用者には制約を見せないため、{@code pg_constraint} を読む。 */
    @Override
    public String primaryKeysSql() {
        return """
                SELECT c.relname, con.conname, a.attname
                  FROM pg_catalog.pg_constraint con
                  JOIN pg_catalog.pg_class c ON c.oid = con.conrelid
                  JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
                 CROSS JOIN LATERAL unnest(con.conkey) WITH ORDINALITY AS k(attnum, ord)
                  JOIN pg_catalog.pg_attribute a ON a.attrelid = con.conrelid AND a.attnum = k.attnum
                 WHERE n.nspname = ?
                   AND con.contype = 'p'
                 ORDER BY c.relname, k.ord
                """;
    }

    @Override
    public String foreignKeysSql() {
        return """
                SELECT c.relname, con.conname, a.attname, rc.relname, ra.attname
                  FROM pg_catalog.pg_constraint con
                  JOIN pg_catalog.pg_class c ON c.oid = con.conrelid
                  JOIN pg_catalog.pg_namespace n ON n.oid = c.relnamespace
                  JOIN pg_catalog.pg_class rc ON rc.oid = con.confrelid
                 CROSS JOIN LATERAL unnest(con.conkey, con.confkey) WITH ORDINALITY AS k(attnum, refattnum, ord)
                  JOIN pg_catalog.pg_attribute a ON a.attrelid = con.conrelid AND a.attnum = k.attnum
                  JOIN pg_catalog.pg_attribute ra ON ra.attrelid = con.confrelid AND ra.attnum = k.refattnum
                 WHERE n.nspname = ?
                   AND con.contype = 'f'
                   AND rc.relnamespace = n.oid
                   AND con.conparentid = 0
                 ORDER BY c.relname, con.conname, k.ord
                """;
    }
}
