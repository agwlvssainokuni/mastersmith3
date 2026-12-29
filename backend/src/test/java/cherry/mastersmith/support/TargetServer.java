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
package cherry.mastersmith.support;

import cherry.mastersmith.target.Product;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.mariadb.MariaDBContainer;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 対象DB の見本。3種類に同じ形の表と行を作る。1回の実行で、種類ごとに1つだけ起動する。
 *
 * <p>アプリは、読むだけの利用者 {@code reader} と、書き込める利用者 {@code writer} でつなぐ。
 */
public final class TargetServer {

    /** {@code "名前"} の引用符と {@code ${…}} の部分だけが、DB の種類で変わる。 */
    private static final String SCHEMA = """
            CREATE TABLE "sales"."customers" (
                "code" VARCHAR(10) NOT NULL PRIMARY KEY,
                "name" VARCHAR(100) NOT NULL,
                "city" VARCHAR(50),
                "phone" VARCHAR(20),
                CONSTRAINT "uq_customers" UNIQUE ("name", "city")
            );
            CREATE TABLE "sales"."orders" (
                "id" ${ID} PRIMARY KEY,
                "status" VARCHAR(20) DEFAULT 'NEW' NOT NULL,
                "customer_code" VARCHAR(10) NOT NULL,
                "amount" DECIMAL(12, 2) NOT NULL,
                "order" INT,
                "note" TEXT,
                CONSTRAINT "ck_orders_amount" CHECK ("amount" < 1000000),
                CONSTRAINT "fk_orders_customer" FOREIGN KEY ("customer_code") REFERENCES "sales"."customers" ("code")
            );
            CREATE TABLE "sales"."order_items" (
                "order_id" BIGINT NOT NULL,
                "line_no" INT NOT NULL,
                "quantity" INT NOT NULL,
                PRIMARY KEY ("order_id", "line_no"),
                CONSTRAINT "fk_items_order" FOREIGN KEY ("order_id") REFERENCES "sales"."orders" ("id")
            );
            CREATE TABLE "sales"."item_notes" (
                "note_id" INT NOT NULL PRIMARY KEY,
                "line" INT NOT NULL,
                "ord" BIGINT NOT NULL,
                CONSTRAINT "fk_notes_item" FOREIGN KEY ("ord", "line")
                    REFERENCES "sales"."order_items" ("order_id", "line_no")
            );
            CREATE TABLE "sales"."商品マスタ" ("商品コード" VARCHAR(10) NOT NULL PRIMARY KEY, "商品名" VARCHAR(50));
            CREATE TABLE "sales"."Mixed `Case" ("CamelCol" INT NOT NULL PRIMARY KEY, "with space; '" VARCHAR(10));
            CREATE TABLE "sales"."no_key" ("a" INT, "b" VARCHAR(10));
            CREATE TABLE "sales"."locked" ("a" INT NOT NULL PRIMARY KEY, "b" VARCHAR(10));
            CREATE TABLE "sales"."typed" (
                "id" INT NOT NULL PRIMARY KEY,
                "small" ${UNSIGNED},
                "big" BIGINT,
                "dec" DECIMAL(20, 5),
                "dbl" DOUBLE PRECISION,
                "flag" BOOLEAN,
                "d" DATE,
                "t" TIME,
                "dt" ${DATETIME}(6),
                "dt3" ${DATETIME}(3),
                "dtz" ${DATETIME_TZ},
                "uid" ${UUID},
                "bin" ${BINARY},
                "js" JSON,
                "calc" INT GENERATED ALWAYS AS ("id" * 2) STORED
            );
            CREATE TABLE "hr"."staff" ("id" INT NOT NULL PRIMARY KEY, "salary" INT);
            CREATE VIEW "sales"."order_view" AS SELECT "id", "status" FROM "sales"."orders";
            INSERT INTO "sales"."customers" VALUES ('C001', '山田商店', '東京', '03-0000-0001');
            INSERT INTO "sales"."customers" VALUES ('C002', '鈴木工業', NULL, NULL);
            INSERT INTO "sales"."orders" ("status", "customer_code", "amount", "order", "note")
                VALUES ('NEW', 'C001', 500, 3, NULL);
            INSERT INTO "sales"."orders" ("status", "customer_code", "amount", "order", "note")
                VALUES ('DONE', 'C002', 1200.5, NULL, '');
            INSERT INTO "sales"."orders" ("status", "customer_code", "amount", "order", "note")
                VALUES ('NEW', 'C002', 99, 1, '午前中');
            INSERT INTO "sales"."商品マスタ" VALUES ('P1', 'りんご');
            INSERT INTO "sales"."Mixed `Case" VALUES (1, 'x');
            INSERT INTO "sales"."no_key" VALUES (1, 'a');
            INSERT INTO "sales"."locked" VALUES (1, 'a');
            INSERT INTO "sales"."typed" ("id", "small", "big", "dec", "dbl", "flag", "d", "t", "dt", "dt3", "dtz",
                    "uid", "bin", "js")
                VALUES (1, 40000, 9223372036854775807, 123456789012345.12345, 1.5, TRUE,
                DATE '2026-12-27', TIME '09:30:00', TIMESTAMP '2026-12-27 09:30:00.123456',
                TIMESTAMP '2026-12-27 09:30:00.123', ${DATETIME_TZ_VALUE},
                '0b0c0d0e-0000-4000-8000-0000000000ff', ${BINARY_VALUE}, '{"a": 1}');
            INSERT INTO "sales"."typed" ("id") VALUES (2)
            """;

    private static final List<String> WRITABLE =
            List.of("customers", "orders", "order_items", "item_notes", "商品マスタ", "Mixed `Case", "no_key", "typed");

    private static final Map<String, String> POSTGRESQL_TOKENS = Map.of(
            "ID", "BIGINT GENERATED BY DEFAULT AS IDENTITY",
            "UNSIGNED", "INT",
            "DATETIME", "TIMESTAMP",
            "DATETIME_TZ", "TIMESTAMP(6) WITH TIME ZONE",
            "UUID", "UUID",
            "BINARY", "BYTEA",
            "DATETIME_TZ_VALUE", "TIMESTAMP WITH TIME ZONE '2026-12-27 09:30:00.123456+09:00'",
            "BINARY_VALUE", "'\\x0102'");

    private static final Map<String, String> MYSQL_TOKENS = Map.of(
            "ID", "BIGINT AUTO_INCREMENT",
            "UNSIGNED", "SMALLINT UNSIGNED",
            "DATETIME", "DATETIME",
            "DATETIME_TZ", "TIMESTAMP(6) NULL",
            "UUID", "CHAR(36)",
            "BINARY", "VARBINARY(100)",
            "DATETIME_TZ_VALUE", "TIMESTAMP '2026-12-27 00:30:00.123456'",
            "BINARY_VALUE", "X'0102'");

    private static final Supplier<TargetServer> POSTGRESQL = once(() -> {
        var container = new PostgreSQLContainer("postgres:18.7").withDatabaseName("app");
        return start(Product.POSTGRESQL, container, 5432, "", POSTGRESQL_TOKENS);
    });
    private static final Supplier<TargetServer> MYSQL = once(() -> {
        var container = new MySQLContainer("mysql:26.10.0")
                .withDatabaseName("sales")
                .withUsername("root")
                .withPassword("test");
        return start(
                Product.MYSQL,
                container,
                3306,
                "?allowPublicKeyRetrieval=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true",
                MYSQL_TOKENS);
    });
    private static final Supplier<TargetServer> MARIADB = once(() -> {
        var container = new MariaDBContainer("mariadb:11.8.10")
                .withDatabaseName("sales")
                .withUsername("root")
                .withPassword("test");
        return start(Product.MARIADB, container, 3306, "?timezone=UTC", MYSQL_TOKENS);
    });

    /** テストのクラスに {@code @ContextConfiguration(initializers = …)} で付けると、アプリがこの対象DB を使う。 */
    public static class UsePostgreSql extends Use {
        public UsePostgreSql() {
            super(Product.POSTGRESQL);
        }
    }

    public static class UseMySql extends Use {
        public UseMySql() {
            super(Product.MYSQL);
        }
    }

    public static class UseMariaDb extends Use {
        public UseMariaDb() {
            super(Product.MARIADB);
        }
    }

    private abstract static class Use implements ApplicationContextInitializer<ConfigurableApplicationContext> {

        private final Product product;

        private Use(Product product) {
            this.product = product;
        }

        @Override
        public void initialize(ConfigurableApplicationContext context) {
            TargetServer server = of(product);
            TestPropertyValues.of(
                            "ms.target.type=" + product.name().toLowerCase(java.util.Locale.ROOT),
                            "ms.target.host=" + server.host,
                            "ms.target.port=" + server.port,
                            "ms.target.database=" + server.database,
                            "ms.target.schema=sales",
                            "ms.target.username=reader",
                            "ms.target.password=reader-test",
                            "ms.target.write-username=writer",
                            "ms.target.write-password=writer-test",
                            "ms.target.parameters=" + (product == Product.MYSQL ? "allowPublicKeyRetrieval=true" : ""))
                    .applyTo(context);
        }
    }

    private final Product product;
    private final String host;
    private final int port;
    private final String database;
    private final String username;
    private final String password;
    private final String url;

    private TargetServer(Product product, JdbcDatabaseContainer<?> container, int port, String options) {
        this.product = product;
        this.host = container.getHost();
        this.port = container.getMappedPort(port);
        this.database = container.getDatabaseName();
        this.username = container.getUsername();
        this.password = container.getPassword();
        this.url = product.dialect().jdbcUrl(this.host, this.port, this.database) + options;
    }

    public static TargetServer of(Product product) {
        return switch (product) {
            case POSTGRESQL -> POSTGRESQL.get();
            case MYSQL -> MYSQL.get();
            case MARIADB -> MARIADB.get();
        };
    }

    private static <T> Supplier<T> once(Supplier<T> supplier) {
        return new Supplier<>() {
            private T value;

            @Override
            public synchronized T get() {
                if (value == null) {
                    value = supplier.get();
                }
                return value;
            }
        };
    }

    private static TargetServer start(
            Product product, JdbcDatabaseContainer<?> container, int port, String options, Map<String, String> tokens) {
        container.start();
        var target = new TargetServer(product, container, port, options);
        target.create(tokens);
        return target;
    }

    private boolean isPostgreSql() {
        return product == Product.POSTGRESQL;
    }

    private void create(Map<String, String> tokens) {
        String sql = SCHEMA;
        for (var token : tokens.entrySet()) {
            sql = sql.replace("${" + token.getKey() + "}", token.getValue());
        }
        execute("CREATE SCHEMA IF NOT EXISTS \"sales\"", "CREATE SCHEMA \"hr\"");
        execute(sql.split(";\\s*\\n"));
        if (isPostgreSql()) {
            execute(
                    "COMMENT ON TABLE \"sales\".\"customers\" IS '取引先'",
                    "COMMENT ON COLUMN \"sales\".\"customers\".\"code\" IS '取引先コード'",
                    "CREATE ROLE reader LOGIN PASSWORD 'reader-test'",
                    "CREATE ROLE writer LOGIN PASSWORD 'writer-test'",
                    "GRANT USAGE ON SCHEMA \"sales\" TO reader, writer",
                    "GRANT SELECT ON ALL TABLES IN SCHEMA \"sales\" TO reader, writer",
                    "GRANT USAGE ON ALL SEQUENCES IN SCHEMA \"sales\" TO writer");
        } else {
            execute(
                    "ALTER TABLE \"sales\".\"customers\" COMMENT = '取引先'",
                    "ALTER TABLE \"sales\".\"customers\" MODIFY \"code\" VARCHAR(10) NOT NULL COMMENT '取引先コード'",
                    "CREATE USER reader IDENTIFIED BY 'reader-test'",
                    "CREATE USER writer IDENTIFIED BY 'writer-test'",
                    "GRANT SELECT ON \"sales\".* TO reader",
                    "GRANT SELECT ON \"sales\".* TO writer");
        }
        for (String table : WRITABLE) {
            execute("GRANT INSERT, UPDATE, DELETE ON \"sales\".\"" + table + "\" TO writer");
        }
    }

    /** テストで作った表を、アプリの2人の利用者が使えるようにする。 */
    public void grant(String... tables) {
        for (String table : tables) {
            execute("GRANT SELECT ON \"sales\".\"" + table + "\" TO reader");
            execute("GRANT SELECT, INSERT, UPDATE, DELETE ON \"sales\".\"" + table + "\" TO writer");
        }
    }

    /** SQL を順に流す。名前は二重引用符で書く（MySQL と MariaDB ではバッククォートに直す）。 */
    public void execute(String... statements) {
        try (Connection connection = open();
                Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(translate(sql));
            }
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    /** SQL で行を押さえたまま、処理をする。 */
    public void whileLocked(String sql, Runnable work) {
        try (Connection connection = open();
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            statement.execute(translate(sql));
            work.run();
            connection.rollback();
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    public String queryString(String sql) {
        try (Connection connection = open();
                Statement statement = connection.createStatement();
                var rs = statement.executeQuery(translate(sql))) {
            return rs.next() ? rs.getString(1) : null;
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection(url, username, password);
    }

    private String translate(String sql) {
        if (isPostgreSql()) {
            return sql;
        }
        // 文字の値（一重引用符の中）は、そのまま残す
        StringBuilder result = new StringBuilder();
        boolean inName = false;
        boolean inValue = false;
        for (char c : sql.toCharArray()) {
            if (c == '\'' && !inName) {
                inValue = !inValue;
                result.append(c);
            } else if (c == '"' && !inValue) {
                inName = !inName;
                result.append('`');
            } else {
                result.append(c == '`' && inName ? "``" : String.valueOf(c));
            }
        }
        return result.toString();
    }

    public Product product() {
        return product;
    }
}
