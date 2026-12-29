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
package cherry.mastersmith.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cherry.mastersmith.MasterSmithApplication;
import cherry.mastersmith.common.config.AppProperties;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** 設定の検証（PLT-010・PLT-020）。誤りの文言に、値が出ないこと。 */
class AppPropertiesTest {

    private static AppProperties.Target target(
            String type, String host, String database, String schema, String username, String writePassword) {
        return new AppProperties.Target(
                type,
                host,
                null,
                database,
                schema,
                username,
                "secret-value",
                "",
                writePassword,
                List.of(),
                Duration.ofSeconds(30),
                10,
                5);
    }

    @Test
    void 対象DB_は_すべて空なら使わない() {
        AppProperties.Target empty = new AppProperties.Target(
                "", "", null, "", "", "", "", "", "", List.of(), Duration.ofSeconds(30), 10, 5);
        assertThat(empty.configured()).isFalse();
        assertThat(empty.writable()).isFalse();
    }

    @Test
    void 対象DB_の_ポートとスキーマは_種類に合わせて補う() {
        AppProperties.Target postgresql = target("PostgreSQL", "db.example.com", "app", "", "reader", "");
        assertThat(postgresql.configured()).isTrue();
        assertThat(postgresql.port()).isEqualTo(5432);
        assertThat(postgresql.schema()).isEqualTo("public");
        AppProperties.Target mysql = target("mysql", "db.example.com", "app", null, "reader", "");
        assertThat(mysql.port()).isEqualTo(3306);
        assertThat(mysql.schema()).isEqualTo("app");
    }

    @Test
    void 対象DB_の設定が一部だけなら_名前だけを出して断る() {
        assertThatThrownBy(() -> target("", "db.example.com", "app", "", "reader", ""))
                .hasMessageContaining("MS_TARGET_TYPE");
        assertThatThrownBy(() -> target("oracle", "db.example.com", "app", "", "reader", ""))
                .hasMessageContaining("MS_TARGET_TYPE");
        assertThatThrownBy(() -> target("mysql", "", "app", "", "reader", "")).hasMessageContaining("MS_TARGET_HOST");
        assertThatThrownBy(() -> target("mysql", "db.example.com/x?a=1", "app", "", "reader", ""))
                .hasMessageContaining("MS_TARGET_HOST");
        assertThatThrownBy(() -> target("mysql", "db.example.com", "app?x=1", "", "reader", ""))
                .hasMessageContaining("MS_TARGET_DATABASE");
        assertThatThrownBy(() -> target("mysql", "db.example.com", "app", "other", "reader", ""))
                .hasMessageContaining("MS_TARGET_SCHEMA");
        assertThatThrownBy(() -> target("mysql", "db.example.com", "app", "", "", ""))
                .hasMessageContaining("MS_TARGET_USERNAME");
        assertThatThrownBy(() -> target("mysql", "db.example.com", "app", "", "reader", "write-secret"))
                .hasMessageContaining("MS_TARGET_WRITE_USERNAME")
                .extracting(Throwable::getMessage)
                .asString()
                .doesNotContain("write-secret", "secret-value", "db.example.com");
    }

    @Test
    void 対応しない内部DB_なら起動しない() {
        assertThatThrownBy(() -> new SpringApplicationBuilder(MasterSmithApplication.class)
                        .run("--spring.datasource.url=jdbc:mysql://db.example.com/app"))
                .hasMessageContaining("MS_DB_URL")
                .hasMessageContaining("PostgreSQL")
                .extracting(Throwable::getMessage)
                .asString()
                .doesNotContain("db.example.com");
    }

    @Test
    void 必須の設定が無ければ起動しない() {
        assertThatThrownBy(() -> new SpringApplicationBuilder(MasterSmithApplication.class)
                        .run("--spring.datasource.url=jdbc:h2:mem:missing"))
                .hasRootCauseMessage("MS_JWT_SECRET を設定してください（32 バイト以上を Base64 にした値。例: openssl rand -base64 48）");
    }
}
