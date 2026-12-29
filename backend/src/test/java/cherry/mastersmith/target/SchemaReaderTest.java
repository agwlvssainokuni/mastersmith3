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
package cherry.mastersmith.target;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cherry.mastersmith.support.TargetServer;
import cherry.mastersmith.target.schema.SchemaReader;
import cherry.mastersmith.target.schema.TargetSchema;
import cherry.mastersmith.target.schema.TargetSchema.TargetColumn;
import cherry.mastersmith.target.schema.TargetSchema.TargetForeignKey;
import cherry.mastersmith.target.schema.TargetSchema.TargetTable;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;

/** 読み取りの利用者で、構造を読めること（DSL-040・REC-050）。 */
abstract class SchemaReaderTest extends cherry.mastersmith.support.ApiTest {

    @Autowired
    private SchemaReader reader;

    @Autowired
    private TargetDatabase database;

    private static TargetColumn column(TargetSchema schema, String table, String column) {
        return schema.table(table).orElseThrow().column(column).orElseThrow();
    }

    @Test
    void 構造を読める() {
        TargetSchema schema = reader.read();
        boolean postgresql = database.product() == Product.POSTGRESQL;

        assertThat(schema.name()).isEqualTo("sales");
        assertThat(schema.tables())
                .extracting(TargetTable::name)
                .containsExactly(
                        "customers",
                        "item_notes",
                        "locked",
                        "Mixed `Case",
                        "no_key",
                        "order_items",
                        "order_view",
                        "orders",
                        "typed",
                        "商品マスタ");
        TargetTable customers = schema.table("customers").orElseThrow();
        assertThat(customers.comment()).isEqualTo("取引先");
        assertThat(customers.column("code").orElseThrow())
                .isEqualTo(new TargetColumn("code", "varchar", 10, null, false, null, false, false, false, "取引先コード"));
        assertThat(schema.table("order_items").orElseThrow().primaryKey()).containsExactly("order_id", "line_no");
        assertThat(schema.table("item_notes").orElseThrow().foreignKeys())
                .containsExactly(
                        new TargetForeignKey(List.of("ord", "line"), "order_items", List.of("order_id", "line_no")));
        TargetTable view = schema.table("order_view").orElseThrow();
        assertThat(view.view()).isTrue();
        assertThat(view.primaryKey()).isEmpty();

        // 自動採番・既定値・計算は、DB が決める
        assertThat(column(schema, "orders", "id").filledByDatabase()).isTrue();
        assertThat(column(schema, "orders", "status").filledByDatabase()).isTrue();
        assertThat(column(schema, "typed", "calc").filledByDatabase()).isTrue();
        assertThat(column(schema, "orders", "customer_code").filledByDatabase()).isFalse();

        assertThat(column(schema, "typed", "dec").precision()).isEqualTo(20);
        assertThat(column(schema, "typed", "dec").scale()).isEqualTo(5);
        assertThat(column(schema, "typed", "small").type()).isEqualTo(postgresql ? "int4" : "smallint unsigned");
        assertThat(column(schema, "typed", "flag").singleBoolean()).isEqualTo(!postgresql);
        // 秒の小数の桁は、DB の既定は、PostgreSQL が 6、ほかが 0
        assertThat(column(schema, "typed", "dt").usualPrecision()).isEqualTo(postgresql);
        assertThat(column(schema, "typed", "dt3").precision()).isEqualTo(3);
        assertThat(column(schema, "typed", "dt3").usualPrecision()).isFalse();
        assertThat(column(schema, "typed", "d").precision()).isNull();
    }

    @Test
    void 読み取りの接続では書けず_書き込みの接続は確定しなければ残らない() throws SQLException {
        String insert = "INSERT INTO " + database.dialect().qualified("sales", "customers") + " ("
                + database.dialect().quote("code") + ", " + database.dialect().quote("name")
                + ") VALUES ('TMP', 'x')";
        assertThatThrownBy(() ->
                        database.read(connection -> connection.createStatement().executeUpdate(insert)))
                .isInstanceOf(SQLException.class);

        assertThat(database.<Integer>write(
                        connection -> connection.createStatement().executeUpdate(insert)))
                .isEqualTo(1);
        assertThat(TargetServer.of(database.product())
                        .queryString("SELECT COUNT(*) FROM \"sales\".\"customers\" WHERE \"code\" = 'TMP'"))
                .isEqualTo("0");
    }

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UsePostgreSql.class)
    static class PostgreSqlTest extends SchemaReaderTest {}

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMySql.class)
    static class MySqlTest extends SchemaReaderTest {}

    @Tag("container")
    @ContextConfiguration(initializers = TargetServer.UseMariaDb.class)
    static class MariaDbTest extends SchemaReaderTest {}
}
